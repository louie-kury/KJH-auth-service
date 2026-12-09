local time = redis.call('TIME')
local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
local window = 3600000
redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now - window)
local latest = redis.call('ZREVRANGE', KEYS[1], 0, 0, 'WITHSCORES')
local retry = 0
if #latest > 0 then
    retry = tonumber(latest[2]) + 60000 - now
end
if redis.call('ZCARD', KEYS[1]) >= 5 then
    local oldest = redis.call('ZRANGE', KEYS[1], 0, 0, 'WITHSCORES')
    retry = math.max(retry, tonumber(oldest[2]) + window - now)
end
if retry > 0 then
    return math.ceil(retry / 1000)
end
redis.call('ZADD', KEYS[1], now, ARGV[1])
redis.call('PEXPIRE', KEYS[1], window)
return 0
