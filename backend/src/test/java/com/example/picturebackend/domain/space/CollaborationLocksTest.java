package com.example.picturebackend.domain.space;

import com.example.picturebackend.exception.BusinessException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CollaborationLocksTest {
    @Test
    void onlyExplicitRequestCanTakeOverAfterRelease() {
        CollaborationLocks locks = new CollaborationLocks();
        assertTrue(locks.acquire(101L, 1L, "first"));
        assertFalse(locks.acquire(101L, 2L, "second"));
        assertTrue(locks.renew(101L, "first"));
        assertThrows(BusinessException.class, () -> locks.check(101L, 2L));
        assertTrue(locks.release(101L, "first"));
        assertFalse(locks.renew(101L, "first"));
        assertFalse(locks.renew(101L, "second"));
        assertTrue(locks.acquire(101L, 2L, "second"));
        assertDoesNotThrow(() -> locks.check(101L, 2L));
        assertFalse(locks.release(101L, "first"));
    }

    @Test
    void closingAnotherTabCannotReleaseTheEditorsLease() {
        CollaborationLocks locks = new CollaborationLocks();
        assertTrue(locks.acquire(101L, 1L, "first"));
        assertFalse(locks.acquire(101L, 1L, "otherTab"));
        assertFalse(locks.release(101L, "otherTab"));
        assertTrue(locks.renew(101L, "first"));
        assertTrue(locks.acquire(102L, 2L, "otherTab"));
    }
}
