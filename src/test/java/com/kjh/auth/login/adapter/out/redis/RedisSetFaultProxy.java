package com.kjh.auth.login.adapter.out.redis;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

final class RedisSetFaultProxy implements AutoCloseable {
    enum Fault {
        BEFORE_FORWARDING,
        AFTER_REDIS_OK
    }

    private final int redisPort;
    private final String faultKey;
    private final Fault fault;
    private final ServerSocket listener;
    private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();
    private final ExecutorService workers = Executors.newCachedThreadPool();
    private final AtomicBoolean closing = new AtomicBoolean();
    private final AtomicBoolean faultInjected = new AtomicBoolean();
    private final AtomicInteger connectionIds = new AtomicInteger();
    private final CompletableFuture<Void> firstFault = new CompletableFuture<>();
    private final CompletableFuture<Void> repeatedFaultKey = new CompletableFuture<>();
    private final List<SetCommand> commands = new CopyOnWriteArrayList<>();

    RedisSetFaultProxy(int redisPort, String faultKey, Fault fault) throws IOException {
        this.redisPort = redisPort;
        this.faultKey = faultKey;
        this.fault = fault;
        listener = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
        workers.execute(this::accept);
    }

    int port() {
        return listener.getLocalPort();
    }

    CompletableFuture<Void> firstFault() {
        return firstFault;
    }

    CompletableFuture<Void> repeatedFaultKey() {
        return repeatedFaultKey;
    }

    List<SetCommand> commands() {
        return List.copyOf(commands);
    }

    private void accept() {
        try {
            while (!closing.get()) {
                Socket client = listener.accept();
                sockets.add(client);
                int id = connectionIds.incrementAndGet();
                workers.execute(() -> relay(client, id));
            }
        } catch (IOException exception) {
            if (!closing.get()) {
                firstFault.completeExceptionally(exception);
            }
        }
    }

    private void relay(Socket client, int id) {
        Socket redis = new Socket();
        sockets.add(redis);
        try (client; redis) {
            redis.connect(new InetSocketAddress("127.0.0.1", redisPort), 3_000);
            var fromClient = new BufferedInputStream(client.getInputStream());
            var fromRedis = new BufferedInputStream(redis.getInputStream());
            var toRedis = redis.getOutputStream();
            var toClient = client.getOutputStream();
            Request request;
            while ((request = readRequest(fromClient)) != null) {
                String key = request.setKey();
                boolean drop = key != null && key.equals(faultKey) && faultInjected.compareAndSet(false, true);
                boolean forward = !drop || fault == Fault.AFTER_REDIS_OK;
                if (key != null) {
                    commands.add(new SetCommand(key, id, forward));
                    if (key.equals(faultKey) && !drop) {
                        repeatedFaultKey.complete(null);
                    }
                }
                if (forward) {
                    toRedis.write(request.frame());
                    toRedis.flush();
                    var reply = new ByteArrayOutputStream();
                    readFrame(fromRedis, reply);
                    if (drop && !"+OK\r\n".equals(reply.toString(StandardCharsets.US_ASCII))) {
                        throw new IOException("Redis did not confirm the faulted SET");
                    }
                    if (!drop) {
                        reply.writeTo(toClient);
                        toClient.flush();
                    }
                }
                if (drop) {
                    firstFault.complete(null);
                    return;
                }
            }
        } catch (IOException | RuntimeException exception) {
            if (!closing.get()) {
                firstFault.completeExceptionally(exception);
            }
        } finally {
            sockets.remove(client);
            sockets.remove(redis);
        }
    }

    private static Request readRequest(InputStream input) throws IOException {
        int marker = input.read();
        if (marker == -1) {
            return null;
        }
        if (marker != '*') {
            throw new IOException("Expected a Redis command array");
        }
        var frame = new ByteArrayOutputStream();
        frame.write(marker);
        int args = Integer.parseInt(readLine(input, frame));
        String operation = null;
        String key = null;
        for (int i = 0; i < args; i++) {
            if (readByte(input) != '$') {
                throw new IOException("Expected a Redis command bulk string");
            }
            frame.write('$');
            int length = Integer.parseInt(readLine(input, frame));
            byte[] data = readBytes(input, length + 2);
            frame.writeBytes(data);
            if (i == 0) {
                operation = new String(data, 0, length, StandardCharsets.US_ASCII);
            } else if (i == 1 && "SET".equalsIgnoreCase(operation)) {
                key = new String(data, 0, length, StandardCharsets.US_ASCII);
            }
        }
        return new Request(frame.toByteArray(), key);
    }

    // Redis HELLO may return a RESP3 map with nested arrays during the Lettuce handshake.
    private static void readFrame(InputStream input, ByteArrayOutputStream frame) throws IOException {
        int marker = readByte(input);
        frame.write(marker);
        String line = readLine(input, frame);
        switch (marker) {
            case '$', '=', '!' -> {
                int length = Integer.parseInt(line);
                if (length >= 0) {
                    frame.writeBytes(readBytes(input, length + 2));
                }
            }
            case '*', '~', '>', '%', '|' -> {
                int size = Integer.parseInt(line);
                int fields = marker == '%' || marker == '|' ? size * 2 : size;
                for (int i = 0; i < fields; i++) {
                    readFrame(input, frame);
                }
            }
            default -> {
                // Simple responses, integers and null values end at the first line.
            }
        }
    }

    private static String readLine(InputStream input, ByteArrayOutputStream frame) throws IOException {
        var line = new ByteArrayOutputStream();
        int next;
        while ((next = readByte(input)) != '\r') {
            line.write(next);
        }
        if (readByte(input) != '\n') {
            throw new IOException("Expected Redis CRLF delimiter");
        }
        line.writeTo(frame);
        frame.write('\r');
        frame.write('\n');
        return line.toString(StandardCharsets.US_ASCII);
    }

    private static int readByte(InputStream input) throws IOException {
        int next = input.read();
        if (next == -1) {
            throw new EOFException("Unexpected end of Redis frame");
        }
        return next;
    }

    private static byte[] readBytes(InputStream input, int length) throws IOException {
        byte[] bytes = input.readNBytes(length);
        if (bytes.length != length) {
            throw new EOFException("Incomplete Redis frame");
        }
        return bytes;
    }

    @Override
    public void close() throws IOException {
        closing.set(true);
        listener.close();
        for (Socket socket : sockets) {
            socket.close();
        }
        workers.shutdownNow();
        try {
            if (!workers.awaitTermination(3, TimeUnit.SECONDS)) {
                throw new IOException("Redis test proxy did not stop");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while stopping Redis test proxy", exception);
        }
    }

    record SetCommand(String key, int connectionId, boolean forwarded) {
    }

    private record Request(byte[] frame, String setKey) {
    }
}
