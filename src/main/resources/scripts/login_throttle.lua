-- Counts one login attempt for a username and reports how long the window still lasts.
-- Atomic: INCR and the expiry are applied together, so parallel attempts cannot slip past the limit
-- and a key can never be left without a TTL.
--
-- KEYS[1]  counter key
-- ARGV[1]  window length in milliseconds
-- returns  { attempts in the current window, remaining window in milliseconds }

local attempts = redis.call('INCR', KEYS[1])
if attempts == 1 then
  redis.call('PEXPIRE', KEYS[1], ARGV[1])
end

local ttl = redis.call('PTTL', KEYS[1])
if ttl < 0 then
  redis.call('PEXPIRE', KEYS[1], ARGV[1])
  ttl = tonumber(ARGV[1])
end

return { attempts, ttl }
