package com.example.picturebackend.domain.space;

import com.lmax.disruptor.EventFactory;
import com.lmax.disruptor.EventHandler;
import com.lmax.disruptor.RingBuffer;
import com.lmax.disruptor.dsl.Disruptor;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import java.util.concurrent.Executors;

/**
 * 协作事件队列：基于 LMAX Disruptor 的单消费者环形缓冲区（容量 1024）。
 *
 * <p>WebSocket 协作中的广播等动作以 Runnable 形式发布到这里，由同一个消费线程按发布顺序依次执行，
 * 保证同一张图片的事件不会乱序，也不会阻塞发起请求的线程。</p>
 */
@Component
public class CollaborationEventQueue {
    private final Disruptor<Event> disruptor = new Disruptor<>(
            (EventFactory<Event>) Event::new, 1024, Executors.defaultThreadFactory());
    private RingBuffer<Event> ringBuffer;

    /** 应用启动时注册消费者并启动 Disruptor。 */
    @PostConstruct
    public void start() {
        disruptor.handleEventsWith((EventHandler<Event>) (event, sequence, endOfBatch) -> {
            Runnable action = event.action;
            // 槽位会被复用，取出后立即清空，避免持有过期引用
            event.action = null;
            if (action != null) action.run();
        });
        ringBuffer = disruptor.start();
    }

    /**
     * 发布一个待执行的动作。缓冲区满时 next() 会等待消费者腾出槽位；
     * 无论写入是否成功都必须 publish，否则序号会卡住后续事件。
     */
    public void publish(Runnable action) {
        long sequence = ringBuffer.next();
        try {
            ringBuffer.get(sequence).action = action;
        } finally {
            ringBuffer.publish(sequence);
        }
    }

    /** 应用关闭时停止消费线程（会先处理完已发布的事件）。 */
    @PreDestroy
    public void stop() {
        disruptor.shutdown();
    }

    /** 环形缓冲区中的槽位，只承载一个待执行动作。 */
    private static final class Event {
        private Runnable action;
    }
}
