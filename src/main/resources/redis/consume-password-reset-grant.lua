if redis.call('HGET', KEYS[1], 'accountId') ~= ARGV[2]
    or redis.call('HGET', KEYS[1], 'loginId') ~= ARGV[3]
    or redis.call('HGET', KEYS[1], 'email') ~= ARGV[4]
    or redis.call('GET', KEYS[4]) ~= ARGV[1] then
    return 0
end
redis.call('DEL', KEYS[1], KEYS[2], KEYS[3], KEYS[4])
return 1
