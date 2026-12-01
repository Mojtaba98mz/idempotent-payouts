package io.github.mojtaba98mz.payouts.lock;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Single-instance Redis lock: {@code SET key token NX PX ttl} to acquire, compare-and-delete in Lua to release.
 *
 * <p>The random token matters: without it, a holder whose lease already expired would delete the lock that
 * a different instance acquired in the meantime.
 */
@Component
public class RedisDistributedLock implements DistributedLock {

    private static final String KEY_PREFIX = "lock:";

    private static final RedisScript<Long> RELEASE_IF_OWNER = new DefaultRedisScript<>("""
            if redis.call('get', KEYS[1]) == ARGV[1] then
                return redis.call('del', KEYS[1])
            end
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;

    public RedisDistributedLock(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public Optional<LockHandle> tryAcquire(String name, Duration leaseTime) {
        String key = KEY_PREFIX + name;
        String token = UUID.randomUUID().toString();
        boolean acquired = Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, token, leaseTime));
        if (!acquired) {
            return Optional.empty();
        }
        LockHandle handle = () -> redis.execute(RELEASE_IF_OWNER, List.of(key), token);
        return Optional.of(handle);
    }
}
