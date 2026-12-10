package com.kjh.auth.withdrawal.domain;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.account.domain.Email;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WithdrawalRegionTest {
    @ParameterizedTest
    @CsvSource({"서울특별시 강남구 테헤란로 123 456호,강남구", "경기도 성남시 분당구 판교로 1,성남시 분당구",
            "충남 홍성군 홍북읍 상세주소,홍성군", "세종특별자치시 한누리대로 1,세종특별자치시",
            "제주특별자치도 제주시 첨단로 1,제주시"})
    void retainsOnlyAdministrativeRegion(String address, String expected) {
        assertEquals(expected, WithdrawalRegion.retain(address));
    }

    @Test
    void discardsUnrecognizedAddressAndReservesDeletedEmailDomain() {
        assertEquals("", WithdrawalRegion.retain("상세 주소 101동 202호"));
        assertEquals("", WithdrawalRegion.retain(null));
        assertThrows(IllegalArgumentException.class, () -> new Email("test@DELETED.INVALID"));
        assertEquals("test@example.com", new Email("TEST@example.com").value());
    }
}
