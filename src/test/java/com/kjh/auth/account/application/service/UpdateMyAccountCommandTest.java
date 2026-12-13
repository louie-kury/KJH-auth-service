package com.kjh.auth.account.application.service;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.account.application.port.in.dto.UpdateMyAccountCommand;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class UpdateMyAccountCommandTest {
    @Test
    void appliesSignupNormalizationAndKeepsOmittedFields() {
        var command = new UpdateMyAccountCommand("　 홍길동 \u0085", null, null);
        assertEquals("홍길동", command.name());
        assertNull(command.phoneNumber());
        assertNull(command.address());
        assertEquals("UpdateMyAccountCommand[redacted]", command.toString());
        assertDoesNotThrow(() -> new UpdateMyAccountCommand("가".repeat(50), "01012345678", "가".repeat(255)));
    }

    @ParameterizedTest
    @MethodSource("invalidChanges")
    void rejectsInvalidChanges(String name, String phone, String address) {
        assertThrows(IllegalArgumentException.class, () -> new UpdateMyAccountCommand(name, phone, address));
    }

    static Stream<Arguments> invalidChanges() {
        return Stream.of(Arguments.of(null, null, null), Arguments.of("", null, null),
                Arguments.of("가", null, null), Arguments.of("가".repeat(51), null, null),
                Arguments.of("홍 길동", null, null), Arguments.of(null, "", null),
                Arguments.of(null, "010-1234-5678", null), Arguments.of(null, "01112345678", null),
                Arguments.of(null, "０１０１２３４５６７８", null), Arguments.of(null, null, ""),
                Arguments.of(null, null, "　 \u0085"), Arguments.of(null, null, "가".repeat(256)));
    }
}
