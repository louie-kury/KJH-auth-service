if redis.call('HGET', KEYS[2], 'digest') == ARGV[2] then return 0 end
if not redis.call('SET', KEYS[1], ARGV[1], 'NX', 'EX', 60) then return -1 end
return 1
