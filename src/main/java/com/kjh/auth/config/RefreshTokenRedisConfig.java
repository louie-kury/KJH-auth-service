package com.kjh.auth.config;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.MaintNotificationsConfig;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.data.redis.autoconfigure.DataRedisConnectionDetails;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.RedisStaticMasterReplicaConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.util.StringUtils;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
class RefreshTokenRedisConfig {
    @Bean(destroyMethod = "shutdown")
    RedisClient refreshTokenRedisClient(RedisConnectionFactory redisFactory, DataRedisConnectionDetails details,
            ObjectProvider<RedisStaticMasterReplicaConfiguration> masterReplica) {
        if (!(redisFactory instanceof LettuceConnectionFactory lettuce)
                || lettuce.getSentinelConfiguration() != null || lettuce.getClusterConfiguration() != null
                || lettuce.getSocketConfiguration() != null || details.getMasterReplica() != null
                || masterReplica.getIfAvailable() != null) {
            throw new IllegalStateException("Refresh token storage requires a standalone Lettuce Redis connection");
        }

        var existingClient = lettuce.getRequiredNativeClient();
        var options = existingClient.getOptions().mutate()
                .autoReconnect(false)
                .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                .maintNotificationsConfig(MaintNotificationsConfig.disabled())
                .build();
        RedisURI endpoint = endpoint(lettuce.getStandaloneConfiguration(), lettuce.getClientConfiguration());
        RedisClient refreshClient = RedisClient.create(existingClient.getResources(), endpoint);
        refreshClient.setOptions(options);
        return refreshClient;
    }

    private static RedisURI endpoint(RedisStandaloneConfiguration server, LettuceClientConfiguration client) {
        RedisURI.Builder uri = RedisURI.Builder.redis(server.getHostName(), server.getPort())
                .withDatabase(server.getDatabase())
                .withSsl(client.isUseSsl())
                .withVerifyPeer(client.getVerifyMode())
                .withStartTls(client.isStartTls())
                .withTimeout(client.getCommandTimeout());
        client.getClientName().ifPresent(uri::withClientName);

        if (client.getRedisCredentialsProviderFactory().isPresent()) {
            var factory = client.getRedisCredentialsProviderFactory().orElseThrow();
            uri.withAuthentication(factory.createCredentialsProvider(server));
        } else if (StringUtils.hasText(server.getUsername())) {
            uri.withAuthentication(server.getUsername(), server.getPassword().toOptional().orElseGet(() -> new char[0]));
        } else {
            server.getPassword().toOptional().ifPresent(uri::withPassword);
        }
        return uri.build();
    }
}
