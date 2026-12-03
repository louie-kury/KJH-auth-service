package com.kjh.auth.common.application.port.out;

public interface PasswordHashPort {
    String hash(String password);
}
