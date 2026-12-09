package com.kjh.auth.withdrawal.application.service;

import static org.mockito.Mockito.*;

import com.kjh.auth.withdrawal.application.exception.WithdrawalException;
import com.kjh.auth.withdrawal.application.exception.WithdrawalException.Error;
import com.kjh.auth.withdrawal.application.port.out.MemberWithdrawalPort;
import com.kjh.auth.withdrawal.application.port.out.WithdrawalStorePort;
import com.kjh.auth.withdrawal.application.port.out.WithdrawalStorePort.PendingWithdrawal;
import java.util.List;
import java.util.UUID;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

class WithdrawalCleanupServiceTest {
    private final WithdrawalStorePort store = mock(WithdrawalStorePort.class);
    private final MemberWithdrawalPort member = mock(MemberWithdrawalPort.class);
    private final UUID first = UUID.randomUUID();
    private final UUID second = UUID.randomUUID();
    private final WithdrawalCleanupService service = new WithdrawalCleanupService(store, member);

    @Test
    void retriesLostAcknowledgementAndConfirmsOnlyCompletedCleanup() {
        when(store.pendingUpperId()).thenReturn(1L);
        when(store.pendingAfter(0, 1, 100)).thenReturn(List.of(new PendingWithdrawal(1, first)));
        when(member.withdrawProfile(first)).thenReturn(true);
        doThrow(new WithdrawalException(Error.SERVICE_UNAVAILABLE)).doNothing().when(store).completeCleanup(first);
        service.retry();
        service.retry();
        verify(member, times(2)).withdrawProfile(first);
        verify(store, times(2)).completeCleanup(first);
    }

    @Test
    void failedOldItemsDoNotStarveLaterAccountsOrWaitForeverForNewRows() {
        when(store.pendingUpperId()).thenReturn(101L);
        when(store.pendingAfter(0, 101, 100)).thenReturn(LongStream.rangeClosed(1, 100)
                .mapToObj(id -> new PendingWithdrawal(id, first)).toList());
        when(store.pendingAfter(100, 101, 100)).thenReturn(List.of(new PendingWithdrawal(101, second)));
        when(member.withdrawProfile(second)).thenReturn(true);
        service.retry();
        service.retry();
        service.retry();
        verify(store, never()).completeCleanup(first);
        verify(store).completeCleanup(second);
        verify(store, times(2)).pendingUpperId();
        verify(store, times(2)).pendingAfter(0, 101, 100);
    }

    @Test
    void lookupFailurePreservesCursorAndRestartRescansDurablePendingRows() {
        when(store.pendingUpperId()).thenReturn(1L);
        when(store.pendingAfter(0, 1, 100)).thenThrow(new WithdrawalException(Error.SERVICE_UNAVAILABLE))
                .thenReturn(List.of(new PendingWithdrawal(1, first)));
        service.retry();
        service.retry();
        new WithdrawalCleanupService(store, member).retry();
        verify(store, times(3)).pendingAfter(0, 1, 100);
        verify(member, times(2)).withdrawProfile(first);
    }
}
