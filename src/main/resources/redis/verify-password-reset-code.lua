local time = redis.call('TIME')
local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
redis.call('ZREMRANGEBYSCORE', KEYS[2], '-inf', now - 3600000)
if redis.call('ZCARD', KEYS[2]) >= 10 then
    local oldest = redis.call('ZRANGE', KEYS[2], 0, 0, 'WITHSCORES')
    return math.ceil((tonumber(oldest[2]) + 3600000 - now) / 1000)
end
local digest = redis.call('HGET', KEYS[1], 'digest')
if digest and digest == ARGV[2] then
    local previous = redis.call('GET', KEYS[4])
    if previous then redis.call('DEL', ARGV[6] .. previous) end
    redis.call('HSET', KEYS[3], 'accountId', ARGV[3], 'loginId', ARGV[4], 'email', ARGV[5])
    redis.call('EXPIRE', KEYS[3], 300)
    redis.call('SET', KEYS[4], ARGV[7], 'EX', 300)
    redis.call('DEL', KEYS[1])
    return 0
end
redis.call('ZADD', KEYS[2], now, ARGV[1])
redis.call('EXPIRE', KEYS[2], 3600)
if digest and redis.call('HINCRBY', KEYS[1], 'failures', 1) >= 5 then
    redis.call('DEL', KEYS[1])
end
return -1
