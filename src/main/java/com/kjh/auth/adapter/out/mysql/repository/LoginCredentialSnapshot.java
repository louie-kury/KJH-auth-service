package com.kjh.auth.adapter.out.mysql.repository;

public record LoginCredentialSnapshot(long accountId, String accountUuid, String passwordHash, boolean eligible) {
    @Override
    public String toString() {
        return "LoginCredentialSnapshot[eligible=" + eligible + "]";
    }
}
