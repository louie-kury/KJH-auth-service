package com.kjh.auth.application.port.out;

public interface PasswordHashPort {
    String hash(String password);
}
