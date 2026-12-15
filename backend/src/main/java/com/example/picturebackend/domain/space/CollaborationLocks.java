package com.example.picturebackend.domain.space;
import com.example.picturebackend.exception.*;
import org.springframework.stereotype.Service;
import java.util.*;

/**
 * 图片协作编辑锁（单进程内存实现）。
 *
 * <p>每把锁是一个 30 秒的租约，编辑者需通过心跳不断续期，超时自动失效。
 * 锁只保存在当前进程内，多实例部署时需改为 Redis 等共享存储。</p>
 */
@Service
public class CollaborationLocks {
    /** 图片 id → [持有者用户 id, 过期时间戳毫秒]。所有方法都加了 synchronized。 */
    private final Map<Long,long[]> locks=new HashMap<>();

    /**
     * 申请或续期锁：先清理所有过期锁；图片未被他人锁住时，把锁记为当前用户并续期 30 秒。
     *
     * @return 被其他成员持有时返回 false
     */
    public synchronized boolean acquire(Long picture,Long user){
        long now=System.currentTimeMillis();locks.entrySet().removeIf(e->e.getValue()[1]<now);
        long[] lock=locks.get(picture);if(lock!=null && lock[0]!=user)return false;
        locks.put(picture,new long[]{user,now+30000});return true;
    }
    /** 写操作前的检查：图片被其他成员持有未过期的锁时抛出异常；无锁时直接放行。 */
    public synchronized void check(Long picture,Long user){
        long[] lock=locks.get(picture);ThrowUtils.throwIf(lock!=null && lock[1]>System.currentTimeMillis() && lock[0]!=user,ErrorCode.OPERATION_ERROR,"另一位成员正在编辑，请稍后重试");
    }
    /** 释放锁：只有持有者本人能释放（如断开 WebSocket 时）。 */
    public synchronized void release(Long picture,Long user){long[] lock=locks.get(picture);if(lock!=null && lock[0]==user)locks.remove(picture);}
}
