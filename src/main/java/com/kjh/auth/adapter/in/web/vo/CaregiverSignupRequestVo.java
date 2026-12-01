package com.kjh.auth.adapter.in.web.vo;

import com.kjh.auth.adapter.in.web.RequestFields;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;
import java.util.Objects;

public final class CaregiverSignupRequestVo {
    private final String loginId;
    private final String name;
    private final String nickname;
    private final String password;
    private final String phoneNumber;
    private final String gender;
    private final String birthDate;
    private final String address;
    private final boolean termsAgreed;
    private final String email;
    private final String emailVerificationProof;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public CaregiverSignupRequestVo(
            @JsonProperty("loginId") String loginId,
            @JsonProperty("name") String name,
            @JsonProperty("nickname") String nickname,
            @JsonProperty("password") String password,
            @JsonProperty("phoneNumber") String phoneNumber,
            @JsonProperty("gender") String gender,
            @JsonProperty("birthDate") String birthDate,
            @JsonProperty("address") String address,
            @JsonProperty("termsAgreed") boolean termsAgreed,
            @JsonProperty("email") String email,
            @JsonProperty("emailVerificationProof") String emailVerificationProof) {
        this.loginId = loginId;
        this.name = name;
        this.nickname = nickname;
        this.password = password;
        this.phoneNumber = phoneNumber;
        this.gender = gender;
        this.birthDate = birthDate;
        this.address = address;
        this.termsAgreed = termsAgreed;
        this.email = email;
        this.emailVerificationProof = emailVerificationProof;
    }

    public static CaregiverSignupRequestVo from(Map<String, Object> body) {
        return new CaregiverSignupRequestVo(RequestFields.text(body, "loginId"),
                RequestFields.text(body, "name"),
                RequestFields.text(body, "nickname"),
                RequestFields.text(body, "password"),
                RequestFields.text(body, "phoneNumber"),
                RequestFields.text(body, "gender"),
                RequestFields.text(body, "birthDate"),
                RequestFields.text(body, "address"),
                Boolean.TRUE.equals(body.get("termsAgreed")),
                RequestFields.text(body, "email"),
                RequestFields.text(body, "emailVerificationProof"));
    }

    @Override
    public String toString() {
        return "CaregiverSignupRequestVo[]";
    }

    @JsonProperty("loginId")
    public String loginId() {
        return loginId;
    }

    @JsonProperty("name")
    public String name() {
        return name;
    }

    @JsonProperty("nickname")
    public String nickname() {
        return nickname;
    }

    @JsonProperty("password")
    public String password() {
        return password;
    }

    @JsonProperty("phoneNumber")
    public String phoneNumber() {
        return phoneNumber;
    }

    @JsonProperty("gender")
    public String gender() {
        return gender;
    }

    @JsonProperty("birthDate")
    public String birthDate() {
        return birthDate;
    }

    @JsonProperty("address")
    public String address() {
        return address;
    }

    @JsonProperty("termsAgreed")
    public boolean termsAgreed() {
        return termsAgreed;
    }

    @JsonProperty("email")
    public String email() {
        return email;
    }

    @JsonProperty("emailVerificationProof")
    public String emailVerificationProof() {
        return emailVerificationProof;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof CaregiverSignupRequestVo that)) return false;
        return Objects.equals(loginId, that.loginId)
                && Objects.equals(name, that.name)
                && Objects.equals(nickname, that.nickname)
                && Objects.equals(password, that.password)
                && Objects.equals(phoneNumber, that.phoneNumber)
                && Objects.equals(gender, that.gender)
                && Objects.equals(birthDate, that.birthDate)
                && Objects.equals(address, that.address)
                && termsAgreed == that.termsAgreed
                && Objects.equals(email, that.email)
                && Objects.equals(emailVerificationProof, that.emailVerificationProof);
    }

    @Override
    public int hashCode() {
        int result = Objects.hashCode(loginId);
        result = 31 * result + Objects.hashCode(name);
        result = 31 * result + Objects.hashCode(nickname);
        result = 31 * result + Objects.hashCode(password);
        result = 31 * result + Objects.hashCode(phoneNumber);
        result = 31 * result + Objects.hashCode(gender);
        result = 31 * result + Objects.hashCode(birthDate);
        result = 31 * result + Objects.hashCode(address);
        result = 31 * result + Boolean.hashCode(termsAgreed);
        result = 31 * result + Objects.hashCode(email);
        return 31 * result + Objects.hashCode(emailVerificationProof);
    }
}
