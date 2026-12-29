package com.example.picturebackend.domain.space;
import com.example.picturebackend.exception.*;
import org.springframework.stereotype.Service;
import java.util.*;

/** One-process lease manager. A lease expires unless renewed by an active editor. */
@Service
public class CollaborationLocks {
    private static final class Lease {
        final Long user;
        final String connection;
        long expires;
        Lease(Long user, String connection, long expires) {
            this.user = user;
            this.connection = connection;
            this.expires = expires;
        }
    }
    private final Map<Long, Lease> locks = new HashMap<>();

    public synchronized boolean acquire(Long picture, Long user, String connection) {
        long now = System.currentTimeMillis();
        locks.values().removeIf(lease -> lease.expires <= now);
        Lease current = locks.get(picture);
        if (current != null && !current.connection.equals(connection)) return false;
        locks.put(picture, new Lease(user, connection, now + 30000));
        return true;
    }

    // A late heartbeat or edit must never grant a new lease.
    public synchronized boolean renew(Long picture, String connection) {
        Lease lease = locks.get(picture);
        long now = System.currentTimeMillis();
        if (lease == null || lease.expires <= now || !lease.connection.equals(connection)) return false;
        lease.expires = now + 30000;
        return true;
    }

    public synchronized void check(Long picture, Long user) {
        Lease lease = locks.get(picture);
        ThrowUtils.throwIf(lease != null && lease.expires > System.currentTimeMillis() && !lease.user.equals(user),
                ErrorCode.OPERATION_ERROR, "另一位成员正在编辑，请稍后重试");
    }

    public synchronized boolean release(Long picture, String connection) {
        Lease lease = locks.get(picture);
        if (lease == null || !lease.connection.equals(connection)) return false;
        locks.remove(picture);
        return true;
    }
}
