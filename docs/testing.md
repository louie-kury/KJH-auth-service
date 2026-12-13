# 인증 서비스 테스트

아래 표는 기능별 검증 기준이다. 자동 테스트 소스는 #52에서 삭제했다. 이 문서의 테스트 클래스와 Gradle 테스트 명령은 삭제 전 검증 기록을 해석할 때 참고한다. 현재 빌드 명령은 [개발 워크플로](workflow.md#로컬-검증)를 따른다.

`RuntimeSettingsTest`는 로컬 `.env` 없이 실제 `application.yml`을 읽어 선택값 누락 시 기본값, 명시적 설정의 우선 적용, 기존 `SPRING_DATASOURCE_*` 입력의 바인딩을 검증한다. 기존 팀 Compose의 파일 경로 기반 JWT 입력만으로 새 Auth를 활성화하는 것은 지원하지 않으므로 키 내용 입력 전환이 필요하다. 원본 Compose를 이용한 실제 컨테이너 시작·DB·Gateway 연결은 별도 검증이다.

`bash deploy/test-prod-cleanup.sh`는 운영 워크플로의 실제 Bash 본문에 가짜 SSH·SCP와 합성 키 내용을 사용해 정상 배포·업로드 실패·배포 SSH 실패·원격 정리 실패를 검증한다. 임시 파일 삭제 시도, 원래 실패 코드 보존, 정리 실패 경고를 확인하며 CI에서도 실행한다. 파일 권한 변경은 모의 처리하므로 실제 EC2 권한·네트워크 단절·Runner 강제 종료를 검증한 것은 아니다.

| 대상 | 관찰 가능한 검증 결과 |
| --- | --- |
| 로그인 (AUTH-001) | 유효한 자격 증명의 성공, 잘못된 자격 증명의 거부, 존재·부재 계정 실패 응답의 일관성 |
| 인증 검증 (AUTH-002) | 유효한 JWT에서 추출한 사용자 ID의 전달, JWT 누락·만료·위조 시 Gateway의 거부, 유효한 JWT로 접근해도 서비스 권한이 없으면 대상 서비스가 거부하는지 확인 |
| 세션 갱신 (AUTH-003) | 유효한 Refresh Token으로 갱신하고 Rotation과 재사용 탐지를 확인한다. 동시 갱신의 세부 사례는 정책 확정 후 정한다. |
| 로그아웃 (AUTH-004) | 현재 세션과 Refresh Token을 폐기하고, 로그아웃 직후 기존 Access Token으로 보내는 이후 보호 요청이 거부되는지 확인한다. 반복 요청은 확정된 계약에 따라 검증한다. 아직 구현되지 않았다. |
| 보호자 가입 및 중복 확인 (AUTH-005, AUTH-012, AUTH-014) | 아이디·닉네임별 사용 가능 여부, 확인한 값을 바꾸면 재확인, 필수 입력과 닉네임 길이 경계, CAREGIVER 자동 부여, 최종 가입에서 아이디·닉네임·이메일 중복 거부 |
| 가입용 이메일 인증 (AUTH-006) | 인증번호 발송·검증과 만료·제한, 동시 검증 시 증명값 한 번 발급, 이메일·목적에 묶인 Redis 증명값과 TTL 확인 |
| 보호자 가입 트랜잭션 (AUTH-005) | 누락·만료·이메일 불일치·소비된 증명 거부, 중복 수정·저장/해싱 실패 후 증명 보존과 재시도, 증명 검증 장애 `503`, 고유값·동일 증명 동시 가입 한 건 성공, 세 테이블 전체 롤백, MySQL 커밋 후 Member 완료 201·대기 202·충돌 409 |
| 가입 증명 처리권 (AUTH-005) | 한 요청만 해싱·저장, 소유자만 해제·소비, 원래 증명 TTL 유지·처리권에 잔여 TTL 적용, 실패 후 해제와 재시도, 획득 응답 유실·해제 장애 시 남은 TTL 동안 `503`, 커밋 후 소비 장애에도 성공 및 처리권 유지. 유효한 증명과 처리권이 남으면 `503`, 소비·삭제 후 `400`, 처리권 획득 뒤 DB 이메일 고유 제약 충돌 시 `409`. 폐기 전 처리권을 얻은 가입은 완료 가능 |
| 이메일 인증 및 복구 (AUTH-006, AUTH-007, AUTH-009, AUTH-010) | 인증번호 만료, 가입 이메일로 아이디 찾기, 이메일 인증 후 비밀번호 재설정, 재설정 후 기존 세션의 동작은 정책 확정 후 검증 |
| 소셜 로그인 (AUTH-008) | 네이버·카카오 연동, 기존 계정 안내 및 로그인 페이지 이동, 신규 닉네임 생성과 변경 |
| 회원 탈퇴 (AUTH-011) | 탈퇴 직후 새 로그인과 같은 이메일 재가입 거부. 기존 세션은 정책 확정 후 검증. |
| 비밀번호 및 로그인 보호 | Unicode NFC 정규화와 코드 포인트 8~64자 경계, 이모지·공백 허용, 제어 문자와 공백만 있는 값 거부, 대소문자 구분 없이 아이디와 같은 비밀번호 거부, 붙여넣기와 자동 완성, 무작위 솔트, 더미 해시와 동일 실패 응답, 재해싱, 헤더 없는 로그인·IP 헤더 무시·동일 피어 반복 요청 |
| 키 운영 (JWKS) | 정상 교체 구간의 유효 토큰 처리, 알 수 없는 키와 조회 실패 시 승인된 재조회·거부 동작, 긴급 폐기 후 허용 지연 내 거부 |

- 증명 폐기는 정상·반복·만료·소비·부재의 동일 성공, 다른 목적 보존, 폐기 후 가입 거부, 형식·출처·본문 오류, Redis 장애와 결과 불명확의 503을 검증한다. 코드·제한 카운터 미변경과 이미 증명 검증을 마친 가입의 완료 허용도 확인한다.

## 세션 식별과 상태 확인의 후속 검증 기준

아래는 [합의된 구조](architecture.md#세션-식별과-상태-확인)의 향후 수용 시나리오다. 현재 테스트가 구현·통과했다는 의미는 아니다.

| 검증 항목 | 기준 |
| --- | --- |
| JWT 발급 | 로그인마다 Auth가 새 세션 ID를 발급하고 JWT의 sid와 일치하는지, 기존 sub·RS256·15분 만료 계약을 유지하는지 확인한다. |
| BFF 보관·쿠키 | BFF가 별도의 세션 ID를 쿠키로 제공하고 그 ID로 Redis에서 토큰·Auth 세션 ID를 조회하는지 확인한다. 브라우저 본문·쿠키에 토큰을 제공하지 않고 HttpOnly·Secure·SameSite=Lax·Path=/·Domain 미지정, 절대 만료와 CSRF 토큰·요청 출처 검증이 적용되는지 확인한다. |
| 로그인 경합 | 같은 계정의 동시 로그인에도 활성 세션은 하나이며, 종료된 이전 세션의 요청이 현재 세션을 종료하거나 되살리지 않는지 실제 Redis에서 검증한다. |
| 만료 경계 | 최초 로그인부터 7일의 절대 만료 경계와 조회·갱신 시 TTL 비연장, JWT가 유효해도 세션 만료 시 거부하는지 확인한다. |
| Gateway 확인 | Gateway가 JWT 검증 후 매 보호 요청에서 Auth 내부 API를 호출하고, 세션의 소유 계정·현재 활성 여부·만료를 모두 확인하는지 검증한다. |
| 오류별 BFF 처리 | 종료·만료·부재·계정 불일치 시 보호 요청 401, 상태 확인 장애·시간 초과 시 503을 확인한다. 장애만으로 BFF 세션·토큰을 삭제하지 않는지도 확인한다. |
| 종료·내부 접근 | 세션 종료 반영 후 확인하는 요청의 즉시 거부, 외부의 상태 확인 API 직접 접근 차단과 내부 호출자 인증을 검증한다. |
| 갱신 재시도 | 같은 토큰·작업 키는 최초 성공부터 60초 동안 동일 결과·추가 Rotation 없음. 다른 작업 키·기간 경과·이전 세션·임의 토큰의 결과를 구분한다. |
| 암호화 재응답 | 암호화 결과의 최대 60초 보관·원자적 반영, 재시도의 TTL 비연장, 종료·만료 시 재응답 제한을 검증한다. |
| BFF 경합 | 같은 세션의 갱신 하나만 실행, 결과 공유, 세대 비교, 지연 응답의 최신 토큰 덮어쓰기·로그아웃 후 복원 금지를 검증한다. |
| 로그아웃 반복 | 종료·만료·부재의 동일 성공, 이전 세션과 현재 세션 분리, 응답 유실 재시도, 503 시 성공 처리·BFF 삭제 금지를 검증한다. |
| 전환·복구 | 기존 토큰 전환·상태 유실·과거 백업 복원 시 재로그인, 실제 failover 중 종료 세션 부활 방지를 검증한다. |
| 응답 컨벤션 | 세션 확인 API의 필수 필드 검증, 전용 비밀값·네트워크 접근 제한, active·reason과 기존 응답 형식, 내부 400·403·503의 Gateway 503 변환을 검증한다. |
| 시간 제한·연결 | Gateway→Auth 세션 확인의 연결 200ms·전체 500ms 초기 제한, 자동 재시도 없음, HTTP 연결 재사용, 세션 종료 401·Access Token 만료·503에 따른 BFF 동작 구분을 검증한다. |

- Redis 처리권이 만료된 뒤 이전 소유자의 해제·결과 저장이 새 처리권이나 최신 토큰에 영향을 주지 않는지 검증한다. 메모리 잠금만 사용한 단일 인스턴스 검증으로 분산 동시성 보장을 보고하지 않는다.

### 갱신·로그아웃 HTTP 계약 검증

아래는 합의한 계약을 구현할 때 검증할 시나리오다. 이번 문서 변경에서 실행한 테스트 결과가 아니다.

| 구분 | 확인할 결과 |
| --- | --- |
| 본문 경계 | 16 KiB 허용·초과 413, 잘못된 JSON·객체 아님 400, 미디어 타입 오류 415 |
| 필드 형식 | 토큰 누락·타입·길이·Base64URL 형식 오류 400, 유효한 43자 표현 허용 |
| UUID | 갱신 작업 키 필수·UUID 검증, Auth 세션 ID·JWT sid·내부 요청 값 일치 |
| 형식과 부재 | 정상 형식의 미등록 토큰은 갱신 401 SESSION_INVALID, 로그아웃 200 data=null |
| 상태와 재사용 | 종료·만료의 SESSION_* 사유, 재사용 401 SESSION_COMPROMISED, 이전 세션이 현재 세션에 영향 없음 |
| 갱신 처리 중 | 동일 작업은 409 REFRESH_IN_PROGRESS. BFF가 세션·토큰·같은 작업 키 보존 |
| 장애·신뢰 | 호출자 검증 실패 403, 저장소·서명·암호화 장애 503. 부재·성공으로 변환하지 않음 |
| 오류 컨벤션 | HTTP와 code 일치, errorCode 분기, 필드별 details, 제출 토큰·비밀값 비노출 |

### 최종 합의 정책의 검증 기준

| 항목 | 검증 시나리오 | 선택 이유 |
| --- | --- | --- |
| 갱신 재시도 | 1회 2초·최대 두 번·200ms/500ms, 같은 키 유지, 60초 초과 중단 | 제한된 복구 기회와 과도한 재요청 방지 |
| 작업 보존 | 프로세스 재시작·처리권 만료 후 미완료 키·토큰 세대로 작업 재개 | 다른 키의 오래된 토큰 제출에 따른 잘못된 재사용 탐지 방지 |
| 처리권 | 10초 만료 뒤 이전 소유자 해제·저장 거부 | TTL만으로는 늦은 작업을 막지 못함 |
| 암호화 | AES-256-GCM 변조·다른 작업 연결 거부, 키 교체 중 60초 결과 재응답 | 결과 기밀성·무결성과 재시도 가용성 |
| 보존 기간 | 현재·사용된 토큰 해시·종료 기록은 원래 세션 만료까지, 결과는 60초 | 재사용·종료 사유 구분과 민감 결과의 최소 보관 |
| 전환·복구 | 점검·재로그인, 보존 불확실한 failover의 503 차단·전체 세션 무효화·확인 후 재개 | 과거 인증 상태 부활 방지 |

Auth 단위·웹·Redis 테스트와 실제 Gateway·BFF 연동 검증을 구분해 결과를 보고한다.

## 테스트 작성 기준

| 테스트 대상 | 검증 범위 |
| --- | --- |
| 도메인 | 값과 상태의 불변식, 허용된 상태 변경, 잘못된 입력의 거부 |
| 애플리케이션 | 입력 포트를 통한 정상·실패·경계 동작, 출력 포트 결과에 따른 업무 처리 |
| 웹 경계 | 입력 해석과 검증, HTTP 상태·헤더·본문, 예외와 오류 코드 매핑 |
| 저장소 통합 | 실제 저장소의 조회·제약·원자성·롤백·동시성 동작 |
| 외부 연동 | 요청·응답 변환, 장애 처리, 계약상 필요한 타임아웃·재시도 동작 |

- 테스트는 관찰 가능한 결과와 계약을 기준으로 작성한다.
- 호출 순서와 호출 횟수는 원자성, 중복 실행 방지 등 기대 동작에 필요한 경우 검증한다.
- 단위 테스트는 출력 포트의 Fake·Mock을 활용해 필요한 조건을 제어한다.
- 시간에 의존하는 테스트는 고정된 `Clock` 등으로 현재 시각을 제어한다. 실제 저장소의 TTL은 해당 저장소 환경에서 별도로 검증한다.
- 정상·실패·경계 조건은 변경 범위와 회귀 위험에 맞춰 선택한다.
- 테스트 데이터는 격리하고 생성한 자원의 정리 또는 만료 방법을 마련한다.
- 명령, 환경, 통과·실패·건너뜀과 미검증 범위를 기록한다. 단위·모의 테스트만으로 실제 저장소·공급자 검증을 보고하지 않는다.

## 환경과 도구 결정

아래는 통합 테스트 환경과 실행 방법이다. 환경 변수로 테스트를 활성화할 때는 `--rerun`을 사용하고 결과에서 실행과 건너뜀을 확인한다.

### Eureka 등록 설정

`EurekaConfigTest`는 기본·`local` 프로필의 Eureka 비활성화와 `docker` 프로필의 등록 서버·서비스 이름·호스트·포트 설정을 검증한다. Docker 설정 검사에서는 Eureka Client를 Mock으로 대체하고 자동 등록을 비활성화해 외부 Eureka에 접속하지 않는다. `OpenApiConfigTest`도 Eureka를 비활성화해 명세 검증을 외부 서비스 발견과 분리한다.

```powershell
.\gradlew.bat test --tests com.kjh.auth.config.EurekaConfigTest --tests com.kjh.auth.config.OpenApiConfigTest
```

설정 테스트만으로 실제 등록 성공을 판단하지 않는다. 서버 배포 후 새 `auth-service` 인스턴스의 `UP` 상태와 등록 호스트·포트, 재시작 후 등록 갱신을 확인한다. 배포 이미지·시점·결과를 기록하고 Gateway 명세 조회·Swagger 표시는 [#30](https://github.com/louie-kury/KJH-auth-service/issues/30)에서 확인한다.

### 로그인·JWKS 배포 검증 (#35)

로컬 검사와 배포 확인은 별도로 기록한다. `LoginJwtConfigTest`는 환경변수 PEM·공개 JWKS 내용 로딩과 정상 서명, 잘못된 입력·키 불일치·kid 오류의 시작 실패 및 비밀값 비노출를, `RsaJwtSignerTest`는 서명·클레임과 키 검증을 확인한다. `LoginControllerTest`는 헤더 없는 로그인·전달 IP 무시·반복 요청·HTTP 오류 계약을 확인한다. 기본 검사는 내 PC의 저장소 루트에서 JDK 17로 `.\gradlew.bat clean build`를 실행한다.

실제 MySQL·Redis를 사용하는 검사는 아래 [JPA 조회·로그인 통합 테스트](#jpa-조회로그인-통합-테스트-auth-001)의 **빈 전용 DB와 전용 Redis**를 준비한 뒤 실행한다. 배포 DB를 대상으로 실행하지 않는다. 서명 키와 검증 계정은 테스트가 생성·정리하며 Brevo 발송은 모의 처리한다. 아래 명령은 내 PC의 저장소 루트에서 실행한다.

```powershell
$env:AUTH001_TEST_MYSQL_PORT = '33306'
$env:AUTH001_TEST_REDIS_PORT = '36379'
try {
    .\gradlew.bat test --rerun --tests com.kjh.auth.login.adapter.in.web.LoginIntegrationTests
} finally {
    Remove-Item Env:AUTH001_TEST_MYSQL_PORT
    Remove-Item Env:AUTH001_TEST_REDIS_PORT
}
```

`LoginIntegrationTests`는 헤더 없는 정상 로그인, IP 헤더와 반복 요청에 영향받지 않는 401, JWKS 공개키와 발급 JWT의 서명·클레임, Refresh Token 해시 저장을 검사한다. Auth 직접 호출 검사이므로 실제 Gateway/BFF 호출 경로를 검증한 결과로 보고하지 않는다.

배포 환경에서는 다음을 확인한다.

1. 대상 환경·이미지 digest·검증 시각, 합의한 issuer·audience·kid, 키 내용을 공급하는 Environment와 Secret 이름을 기록한다. 키 내용·비밀값은 기록하지 않는다.
2. Gateway와 같은 내부 네트워크에서 합의한 JWKS 주소에 접속해 200과 공개 RSA 키만 있는 `keys` 배열을 확인한다. 개인키 필드 `d`·`p`·`q`·`dp`·`dq`·`qi`·`oth`가 없고 active kid가 포함되어야 한다.
3. 합의된 호출 경로의 격리 계정으로 BFF·IP 헤더 없이 정상 로그인 200과 `Cache-Control: no-store`, 잘못된 비밀번호의 `401 INVALID_CREDENTIALS`를 확인한다. 동일 피어에서 반복 요청해도 IP 한도 429가 발생하지 않는지 확인한다.
4. 발급 토큰을 외부 JWT 분석 사이트에 보내지 않고 메모리에서 검증한다. 내부 JWKS의 같은 kid로 RS256 서명을 확인하고 `iss`·`aud`·`sub(account.uuid)`·`iat`·`exp`, 900초 수명을 확인한다. 단순 디코딩만으로 서명 검증을 대신하지 않는다.
5. 피어 주소나 전달 IP 헤더의 누락·오류·중복이 Auth 로그인 결과에 영향을 주지 않는지 확인한다. Gateway의 접근 제한과 실제 BFF 연동은 별도 검증하며 이번 Auth 변경으로 완료됐다고 판단하지 않는다.
6. 응답 본문·Authorization·쿠키·비밀번호·토큰·개인키를 결과에 남기지 않는다. 검증 계정과 생성된 Refresh Token의 정리 절차를 따르고, 검증용으로 허용한 임시 접근은 회수한다.

결과는 `검사 / 환경·이미지 / 기대 결과 / 관찰 결과 / 통과·실패·미실행 / 미실행 사유`로 기록한다. Gateway JWT 검증·사용자 ID 전달, BFF 토큰 보관, 세션·갱신·로그아웃은 Auth 단독 확인과 구분한다. 대상 환경·키 주입·호출 경로가 확정되지 않았거나 실제 배포 검증이 남았다면 #35의 해당 완료 기준은 미완료다.

#### #35 로컬 확인 기록 (2026-12-03)

애플리케이션 코드 기준 커밋 `a5ea819`, 작업 브랜치 `feat/35-login-jwks-deployment`에서 JDK 17.0.20.1로 확인했다. 애플리케이션 코드·기본 활성화 설정은 변경하지 않았다. 이후 `1d46946`에서 개발 서버 적용 절차와 비밀 파일 제외 설정을 기록했다. 외부 Compose 변경은 Auth Git 커밋에 포함되지 않으며 서버 반영이 별도로 필요하다.

| 검사 | 환경 | 결과 |
| --- | --- | --- |
| `clean build` | Windows, JDK 17 | 성공. 테스트 총 241개 중 201개 실행·40개 건너뜀, 실패·오류 0개. 외부 저장소 조건부 테스트는 별도 실행 대상이다. |
| `LoginIntegrationTests` (`--rerun`) | 임시 MySQL 8.4.13·Redis 8.2.11, 임시 키·계정, 루프백 신뢰 피어, Brevo 모의 처리 | 2개 실행·성공, 건너뜀·실패·오류 0개. V1·V2 적용, 로그인 HTTP·서명·클레임·공개 JWKS·Refresh Token 저장을 확인했다. 테스트 후 전용 컨테이너를 정리했다. |
| 키 생성 명령 자체 검사 | PowerShell·Git Bash/OpenSSL 명령, 임시 폴더 | 성공. RSA 3072비트 키 생성, 공개 JWKS로 개인키의 SHA256/PKCS#1 서명 검증, 기존 키 덮어쓰기 거부를 확인하고 임시 키를 정리했다. README의 현재 등록용 생성 안내는 Git Bash 방식이다. 이후 실제 개발 배포용 키 생성·Secret 등록·주입도 진행했으며 아래 실환경 기록과 구분한다. |
| Compose 구성 검사 | 서버와 동일하다고 확인받은 로컬 참고 Compose, Docker Compose v5.6.0 | `config --quiet` 성공. 구성 자체 검사에서 기본 비활성화·빈 신뢰 피어·명시적 JWT 입력 반영·컨테이너 키 경로·읽기 전용 마운트·Windows 호스트 키 경로를 확인했다. 기존 서비스 설정을 보존했다. 컨테이너 시작과 실제 파일 읽기는 검증하지 않았다. |
| Organization Secrets 자동 주입 | `deploy-dev.yml`의 실제 PowerShell 본문, 모의 Docker·합성 키 내용·임시 폴더 | PowerShell 문법과 10가지 자체 검사 성공. 비활성·Secret 없음의 기존 배포, 활성·Secret 없음 차단, 한쪽 Secret만 있는 경우·잘못된 JSON·쓰기 가능한 마운트·JWKS 개인키 필드·kid 불일치 거부, 비활성 상태의 파일 준비, 동일 키 재사용, 다른 기존 키 보존을 확인했다. 테스트에서 최종 `exit`는 실패 시 예외로 바꿔 검사했으며 실제 Actions·Docker 배포와 암호학적 키 검증은 포함하지 않는다. |
| PR #36 kid 대소문자 회귀 검사 | 실제 PowerShell 본문, 모의 Docker·합성 키 내용·임시 폴더 | 4가지 검사 성공. 기존 `-eq`가 대소문자 불일치를 허용해 파일을 만드는 버그를 재현했다. `-ceq` 수정 후 불일치는 디렉터리·키 파일 생성과 배포 호출 전에 거부하고, 정확한 kid는 허용했다. 대소문자만 다른 kid 두 개 중 정확히 일치하는 키 하나를 선택하는 경우도 확인했다. 최종 `exit`는 예외로 치환했으며 실제 서버 검증은 아니다. |
| 워크플로 YAML 검사 | 기존 Gradle 캐시의 SnakeYAML 2.7 | 중복 키 금지로 파싱 성공. 두 Secret 참조와 PowerShell run 블록을 확인했다. 새 의존성을 추가하지 않았다. |
| 실제 개발 서버 배포 확인 | `dev` → Windows PC의 `C:\Users\G28\Desktop\docker-compose` | 완료. PR #36 머지 후 Actions 재실행으로 배포가 성공했다. 사용자 실행 결과로 키 파일 읽기·정상/실패 로그인·내부 JWKS·JWT 검증과 비활성화 복구를 확인했다. 근거와 검증 경로는 아래 실환경 기록을 따른다. |
| 실제 Gateway/BFF 연동 | 로컬 Gateway `5b997b2`는 HMAC·추가 클레임 기반이며 BFF 인증·IP 검증 전달이 없다. 로컬 Next.js `bfca5a6`는 기본 화면만 있다. | 미실행. RS256 검증과 BFF·신뢰 전달은 별도 구현 대상이며 현재 일반 Gateway 로그인 경로를 활성화하지 않는다. |
| EC2 배포 | 개발 서버 검증 후 `main` → EC2 | 미실행. EC2의 Compose·키·식별값과 실제 호출 경로는 후속 확인 대상이다. |

#### #35 개발 배포 서버 확인 기록 (2026-12-03)

대상은 **G28 Windows 개발 배포 서버**이며 Compose 폴더는 `C:\Users\G28\Desktop\docker-compose`다. 내 PC(G24)·EC2와 구분한다. 구현은 [PR #36](https://github.com/louie-kury/KJH-auth-service/pull/36)에서 `dev`로 머지됐다. 배포 대상 커밋은 `8bccbfc1233d818a2d39ff298d5f9a593a2a2e82`, 이미지는 개발 배포의 `auth:latest` 태그다. 이미지 digest는 이 기록에서 확인하지 않았다.

GitHub Actions의 빌드·테스트·이미지 게시와 개발 서버 배포 성공은 API로 직접 확인했다. 서버 명령은 사용자가 배포 서버에서 실행했으며, 아래 서버 검증 결과는 대화로 전달받은 출력에 근거한다. 계정 아이디·비밀번호·UUID·토큰·개인키 내용은 기록하지 않는다.

| 항목 | 실행 조건과 확인 결과 |
| --- | --- |
| 키 준비·주입 | 내 PC에서 새 RSA 3072비트 JWT 전용 키 쌍을 생성하고 서명 일치를 검증했다. 사용자가 `AUTH_DEV_JWT_PRIVATE_KEY_PEM`·`AUTH_DEV_JWT_PUBLIC_JWKS` 등록 완료를 알렸다. 최초 배포는 기존 서버 파일과 Secret 내용 차이로 중단됐으며 덮어쓰지 않았다. 사용자가 기존 파일을 백업한 뒤 [Actions 실행 47038757461](https://github.com/louie-kury/KJH-auth-service/actions/runs/47038757461)의 실패한 작업을 재실행해 두 번째 시도에서 성공했다. |
| 파일·마운트 | 호스트의 `C:\ProgramData\KJH\Auth\keys`를 컨테이너 `/run/auth-keys`에 읽기 전용으로 연결했다. 사용자가 컨테이너 내부 `private.pem`·`jwks.json`의 `test -r` 두 건 모두 성공했다고 전달했다. |
| 검증 경로 | `AUTH_LOGIN_JWT_ENABLED=true`, `AUTH_LOGIN_TRUSTED_PEERS=127.0.0.1`로 일시 활성화했다. 검증용 curl 컨테이너가 Auth 컨테이너의 네트워크를 공유해 `127.0.0.1:8080`으로 직접 호출하고 지정한 검증용 `X-Client-IP`를 전달했다. 실제 Gateway/BFF 신뢰 전달을 검증한 경로는 아니다. |
| 로그인 | 사용자 관리 테스트 계정으로 정상 로그인 HTTP 200, 무작위 잘못된 비밀번호로 HTTP 401·`INVALID_CREDENTIALS`를 확인했다. 비밀번호는 가림 입력 후 메모리에서 JSON으로 전달했으며 명령 인수나 출력에 넣지 않았다. |
| 공개키 조회 | 루프백의 `/.well-known/jwks.json` HTTP 200을 확인했다. 이어 Auth와 같은 Compose 네트워크의 검증용 컨테이너에서 `http://auth-service:8080/.well-known/jwks.json`을 조회해 공개키 전용이며 JWT의 kid와 일치하는 키로 서명을 검증했다. |
| JWT | 사용자가 검증 스크립트의 성공 출력을 전달했다. RS256 서명·kid `auth-dev-01`·issuer `https://auth.dev.example.invalid`·audience `gateway-dev`·DB에서 확인한 테스트 계정 `account.uuid`와 sub 일치·iat/exp 시각 유효성·900초 수명이 모두 통과했다. |
| 검증 명령 자체 검사 | 로그인 안내 명령은 모의 응답으로 정상/잘못된 비밀번호·토큰 누락·요청 제한과 Unicode/따옴표/역슬래시 JSON 처리를 확인했다. JWT 안내 명령은 메모리상의 RSA 테스트 키·모의 Docker로 정상 서명·서명 변조·issuer/계정 UUID/kid 불일치·만료·수명 오류·JWKS 개인키 필드 거부 8건을 검증했다. 이 자체 검사와 위 실제 서버 결과를 구분한다. |
| 검증 후 복구 | 사용자에게 `.env`의 로그인 비활성화와 신뢰 피어 초기화를 안내했다. 사용자가 Auth 재생성 후 `AUTH_LOGIN_JWT_ENABLED` 출력 `false`를 전달해 비활성화 복구를 확인했다. 검증 스크립트는 Access Token 변수를 초기화하며, 기존 테스트 계정은 삭제하지 않는다. 로그인으로 저장된 Refresh Token 해시는 별도 삭제하지 않고 기존 7일 만료 정책을 따른다. |

위 #35 기록은 2026-12-03 당시 구현의 확인 결과이며 현재 로그인 계약의 검증 결과가 아니다. #38의 출처·IP 정책 변경은 내 PC 검사와 배포 확인을 구분하고, Gateway/BFF·EC2 적용은 별도로 검증한다.

### Flyway 실행 기준

| 환경 | 실행 기준 |
| --- | --- |
| 기본 애플리케이션 설정 | `application.yaml`의 `spring.flyway.enabled=false`를 따른다. |
| 보호자 가입 통합 테스트(AUTH-005) | 테스트 설정의 `spring.flyway.enabled=true`로 임시 MySQL에 V1, V2 마이그레이션을 순서대로 적용한다. |
| JPA 조회·로그인 커밋 통합 테스트 | `AUTH001_TEST_MYSQL_PORT`의 격리된 MySQL에 Flyway로 V1, V2를 적용하고 JPA 매핑을 검증한다. |
| 저장소 접속 테스트 | Flyway와 SQL 초기화를 비활성화하고 연결·배포 이메일 스키마를 읽기 전용으로 확인한다. |

기본 설정의 비활성화는 운영 배포의 마이그레이션 절차를 정한 것이 아니다. 운영에서는 승인된 배포 절차와 실행 환경 설정을 따른다.

기본 테스트는 다음 외부 저장소 테스트를 건너뛴다. 저장소 루트의 `.env`에 MySQL과 Redis 연결 정보를 설정하고, 테스트 전용 환경을 사용한다. 인증번호 통합 테스트는 Brevo 호출을 모의 처리하며 실행마다 고유 접두어의 Redis 테스트 키를 생성한다. 키는 최대 1시간 뒤 만료된다. 접속 테스트는 MySQL 연결·버전과 `information_schema`의 이메일 컬럼·고유 인덱스를 `SELECT`로 확인하고 Redis `PING`·`INFO`를 수행한다. `account.email`의 `varchar(254)`, `NOT NULL`, `utf8mb4_0900_ai_ci`와 전체 이메일 컬럼만 포함한 `uk_account_email` 고유 인덱스를 확인하며 DDL이나 데이터 변경은 수행하지 않는다.

가입 이메일 차단은 다음 경계를 구분해 검증한다.

- `EmailVerificationIntegrationTests`는 실제 Redis와 HTTP 경로를 사용하지만 이메일 조회 포트와 Brevo 발송은 모의 처리한다. 이 결과만으로 실제 MySQL 이메일 조회를 검증했다고 보고하지 않는다.
- `CaregiverSignupIntegrationTests`는 아래 임시 MySQL·Redis 환경에서 실제 이메일 조회와 가입 고유 제약을 검증하며, Brevo 발송은 모의 처리한다. 신규 이메일의 정상 발송·증명 발급, 기존·탈퇴 이메일의 발송·증명 발급 거부, 발송 후 가입된 이메일의 올바른 코드 검증 거부와 증명 미발급을 확인한다.
- 이메일 로컬 파트와 도메인의 대소문자 변형을 같은 주소로 조회·인증·가입 처리하는지 확인한다. `+tag`와 점은 보존하며, V2 적용 후 실제 DB 조회·고유 제약도 같은 비교 기준인지 검증한다.

Windows PowerShell에서 각각 실행한다.

```powershell
$env:AUTH006_INTEGRATION_TEST = 'true'
.\gradlew.bat test --rerun --tests com.kjh.auth.signup.adapter.in.web.EmailVerificationIntegrationTests
Remove-Item Env:AUTH006_INTEGRATION_TEST

$env:AUTH_STORAGE_CONNECTION_TEST = 'true'
.\gradlew.bat test --rerun --tests com.kjh.auth.DeployedStorageConnectionTests
Remove-Item Env:AUTH_STORAGE_CONNECTION_TEST
```

Git Bash에서 각각 실행한다.

```bash
AUTH006_INTEGRATION_TEST=true ./gradlew test --rerun --tests com.kjh.auth.signup.adapter.in.web.EmailVerificationIntegrationTests
AUTH_STORAGE_CONNECTION_TEST=true ./gradlew test --rerun --tests com.kjh.auth.DeployedStorageConnectionTests
```

- 호출자 계약, 빌드·CI와 실제 의존성을 확인해 단위·통합·계약 테스트를 나눈다. 저장 원자성·경합·키 교체·장애 복구에 필요한 실제 환경과 격리 방법을 정하고, 재현 가능한 명령은 [워크플로](workflow.md#로컬-검증)에 기록한다.

### 보호자 회원가입 통합 테스트 (AUTH-005)

저장소 루트에서 Docker와 JDK 17을 사용해 실행한다. 임시 MySQL 8.4.13 컨테이너가 빈 `svc_identity` 스키마를 만들고, 테스트 시작 시 Flyway가 V1, V2를 순서대로 적용한다. Redis 8.2.11도 전용 컨테이너로 실행한다. 아래 명령은 로컬 포트 `33306`과 `36379`를 사용하고 종료 시 컨테이너를 정리한다.

Windows PowerShell에서 실행한다.

```powershell
$mysql = $null
$redis = $null
try {
    $mysql = docker run -d --rm -p 127.0.0.1:33306:3306 -e MYSQL_ROOT_PASSWORD=local-root -e MYSQL_DATABASE=svc_identity -e MYSQL_USER=auth005 -e MYSQL_PASSWORD=local-test mysql:8.4.13
    if ($LASTEXITCODE -ne 0) { throw 'MySQL 컨테이너 시작 실패' }
    $redis = docker run -d --rm -p 127.0.0.1:36379:6379 redis:8.2.11
    if ($LASTEXITCODE -ne 0) { throw 'Redis 컨테이너 시작 실패' }
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        docker exec -e MYSQL_PWD=local-test $mysql mysql -h127.0.0.1 -uauth005 svc_identity -e 'SELECT 1' 2>$null | Out-Null
        if ($LASTEXITCODE -eq 0) { break }
        Start-Sleep -Seconds 1
    }
    if ($attempt -eq 60) { throw 'MySQL 준비 시간 초과' }
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        $redisPing = docker exec $redis redis-cli PING 2>$null
        if ($LASTEXITCODE -eq 0 -and $redisPing -eq 'PONG') { break }
        Start-Sleep -Seconds 1
    }
    if ($attempt -eq 60) { throw 'Redis 준비 시간 초과' }
    $env:AUTH005_INTEGRATION_TEST = 'true'
    $env:AUTH005_MYSQL_URL = 'jdbc:mysql://127.0.0.1:33306/svc_identity?allowPublicKeyRetrieval=true&sslMode=DISABLED'
    $env:AUTH005_MYSQL_USERNAME = 'auth005'
    $env:AUTH005_MYSQL_PASSWORD = 'local-test'
    $env:AUTH005_REDIS_PORT = '36379'
    .\gradlew.bat test --rerun --tests com.kjh.auth.signup.adapter.in.web.CaregiverSignupIntegrationTests
    if ($LASTEXITCODE -ne 0) { throw 'AUTH-005 통합 테스트 실패' }
} finally {
    Remove-Item Env:AUTH005_INTEGRATION_TEST, Env:AUTH005_MYSQL_URL, Env:AUTH005_MYSQL_USERNAME, Env:AUTH005_MYSQL_PASSWORD, Env:AUTH005_REDIS_PORT -ErrorAction SilentlyContinue
    if ($redis) { docker stop $redis | Out-Null }
    if ($mysql) { docker stop $mysql | Out-Null }
}
```

Git Bash에서 실행한다.

```bash
(
  set -e
  mysql=''
  redis=''
  cleanup() {
    if [ -n "$redis" ]; then docker stop "$redis" >/dev/null || true; fi
    if [ -n "$mysql" ]; then docker stop "$mysql" >/dev/null || true; fi
  }
  trap cleanup EXIT
  mysql=$(docker run -d --rm -p 127.0.0.1:33306:3306 -e MYSQL_ROOT_PASSWORD=local-root -e MYSQL_DATABASE=svc_identity -e MYSQL_USER=auth005 -e MYSQL_PASSWORD=local-test mysql:8.4.13)
  redis=$(docker run -d --rm -p 127.0.0.1:36379:6379 redis:8.2.11)
  for ((attempt = 0; attempt < 60; attempt++)); do
    if docker exec -e MYSQL_PWD=local-test "$mysql" mysql -h127.0.0.1 -uauth005 svc_identity -e 'SELECT 1' >/dev/null 2>&1; then break; fi
    sleep 1
  done
  if [ "$attempt" -eq 60 ]; then printf '%s\n' 'MySQL 준비 시간 초과' >&2; exit 1; fi
  for ((attempt = 0; attempt < 60; attempt++)); do
    if [ "$(docker exec "$redis" redis-cli PING 2>/dev/null)" = 'PONG' ]; then break; fi
    sleep 1
  done
  if [ "$attempt" -eq 60 ]; then printf '%s\n' 'Redis 준비 시간 초과' >&2; exit 1; fi
  AUTH005_INTEGRATION_TEST=true \
    AUTH005_MYSQL_URL='jdbc:mysql://127.0.0.1:33306/svc_identity?allowPublicKeyRetrieval=true&sslMode=DISABLED' \
    AUTH005_MYSQL_USERNAME=auth005 AUTH005_MYSQL_PASSWORD=local-test AUTH005_REDIS_PORT=36379 \
    ./gradlew test --rerun --tests com.kjh.auth.signup.adapter.in.web.CaregiverSignupIntegrationTests
)
```

기능 범위는 [요구사항](requirements.md), 정상·거부 조건은 [보안](security.md)과 [API 계약](api.md)을 기준으로 확정한다.

### JPA 조회·로그인 통합 테스트 (AUTH-001)

위와 같은 임시 MySQL 8.4.13 환경을 사용하되, 빈 `svc_identity` DB와 테스트 계정 `auth001` / `auth001_test_password`를 준비한다. `AUTH001_TEST_MYSQL_PORT`는 해당 MySQL의 로컬 포트다. 아래 테스트는 Flyway로 V1, V2를 적용하고 테스트 데이터를 추가·삭제하므로 배포 DB에 연결하지 않는다.

- `JpaLookupIntegrationTests`는 실제 JPA 조회로 이메일·아이디·닉네임의 비교 기준과 로그인 자격 증명·상태 조회를 검증한다. 로그인 조회가 계정 ID·UUID, 비밀번호 해시, 활성 상태 비교 결과, 삭제 시각을 단일 SELECT로 읽는지도 확인한다.
- 같은 테스트에서 격리 DB의 `account.status` 콜레이션을 `utf8mb4_0900_bin`과 `utf8mb4_0900_ai_ci`로 각각 바꾸고, `Active` 상태의 조회·커밋 결과가 기존 SQL 판정과 일치하는지 확인한다. 테스트 후 V1의 `utf8mb4_0900_bin`으로 복원하므로 테이블 변경 권한이 필요하며 전용 테스트 DB에서만 실행한다.
- `MysqlLoginCredentialCommitIntegrationTests`는 JPA 커밋·재검증, 갱신 실패 시 롤백과 잠금 해제, 동시 재해싱과 계정·자격 증명 변경 경합을 검증한다. 실패 주입용 트리거를 생성하므로 테스트 계정에 `TRIGGER` 권한이 필요하다. 바이너리 로그가 활성화된 전용 테스트 MySQL은 시작 시 `--log-bin-trust-function-creators=1`을 지정한다. 운영 설정에 적용하지 않는다.
- `LoginIntegrationTests`는 MySQL과 Redis를 사용해 로그인 HTTP 계약과 토큰 저장을 검증한다. Redis 8.2.11 전용 인스턴스의 로컬 포트를 `AUTH001_TEST_REDIS_PORT`에 설정한다. 가입 메일 발송 Bean은 테스트에서 대체하므로 Brevo API 키와 발신 주소가 필요 없다. 서명 키는 테스트에서 생성·정리한다.

Windows PowerShell에서 준비한 MySQL 포트를 설정한 뒤 저장소 테스트를 실행한다.

```powershell
$env:AUTH001_TEST_MYSQL_PORT = '33306'
try {
    .\gradlew.bat test --rerun --tests com.kjh.auth.account.adapter.out.mysql.JpaLookupIntegrationTests --tests com.kjh.auth.account.adapter.out.mysql.MysqlLoginCredentialCommitIntegrationTests
} finally {
    Remove-Item Env:AUTH001_TEST_MYSQL_PORT
}
```

로그인 HTTP 통합 테스트는 위 환경 변수와 `AUTH001_TEST_REDIS_PORT`를 함께 설정한 뒤 `.\gradlew.bat test --rerun --tests com.kjh.auth.login.adapter.in.web.LoginIntegrationTests`로 실행한다. Git Bash에서도 같은 환경 변수를 설정하고 `./gradlew test --rerun --tests com.kjh.auth.login.adapter.in.web.LoginIntegrationTests`로 실행한다. 환경 변수만 변경하면 Gradle이 `UP-TO-DATE`로 판단해 이전의 건너뛴 결과가 남을 수 있으므로 `--rerun`으로 테스트를 다시 실행한다. 테스트 후 환경 변수와 임시 컨테이너를 정리한다.

로그인 Redis 전용 테스트는 격리된 Redis 8.2.11의 로컬 포트를 `AUTH001_TEST_REDIS_PORT`에 설정하고 다음 클래스들을 `--rerun --tests`로 실행한다. 테스트 결과에서 실행과 건너뜀을 확인한다.

- `com.kjh.auth.login.adapter.out.redis.RedisRefreshTokenStoreIntegrationTests`
- `com.kjh.auth.login.adapter.out.redis.RedisRefreshTokenNoReplayIntegrationTests`

## 검증 실행 순서

변경 영향에 필요한 검사만 작은 범위부터 실행한다. 저장소에서 요구하는 최종 전체 빌드는 유지한다.

1. **환경 확인:** JDK 17의 실제 실행 경로, 사용 포트, 격리 DB와 필요한 스키마·인덱스, 실행할 JAR를 확인한다. 기존 프로세스를 재사용할지 새로 띄울지 정하고 종료 방법도 준비한다. 배포 DB를 테스트 대상으로 사용하지 않는다.
2. **컴파일·변경 기능 테스트:** 컴파일과 변경한 기능의 단위·웹 테스트부터 실행한다. 실패하면 통합 서비스를 띄우기 전에 원인을 수정한다.
3. **저장소 통합 테스트:** 변경에 필요한 MySQL·Redis 등의 통합 테스트를 격리 환경에서 실행한다. 환경 변수 때문에 건너뛴 검사는 통과로 기록하지 않는다.
4. **실제 서비스 연동:** 검증용 JAR를 임시 디렉터리에 복사해 실행한다. DB 초기화는 서비스 시작 전에 마치며, 시작 시 생성한 유일 인덱스를 실행 중에 삭제하지 않는다. Windows에서는 JDK의 실제 java.exe를 사용하고 실행한 PID를 기록한다. 준비 상태를 확인한 뒤 요청한다.
5. **종료·최종 빌드:** 테스트 프로세스의 PID와 포트 리스너 종료를 확인하고 임시 자원·키를 정리한다. 최종 코드에 대해 JDK 17과 Gradle Wrapper로 `clean build`를 실행한다. 실행 중인 JAR가 있는 경로를 clean 대상으로 삼지 않는다.

### 명령 작성과 재실행 기준

- Git Bash로 작업할 때는 직접 실행하고 다른 셸 안에 중첩하지 않는다. 긴 절차는 UTF-8 스크립트 파일로 작성하며 구문을 확인한 뒤 실행한다.
- 실패 시 코드·검증 스크립트·환경 중 원인을 확인하고 수정한 뒤 실패한 검사부터 다시 실행한다. 원인이 불명확한 상태로 전체 절차를 반복하지 않는다.
- 통과한 검사에 영향을 주는 코드·설정·환경 변경이나 해결되지 않은 우려가 없다면 해당 검사를 반복하지 않는다. 최종 전체 빌드가 통과한 뒤 문서만 수정했다면 문서와 diff를 확인하고 빌드는 다시 실행하지 않는다.
- 검사별 실행 명령·소요 시간·결과·건너뜀을 기록한다. 동시에 실행한 검사의 시간을 합산해 전체 소요 시간으로 보고하지 않는다.

## Member 가입 연동 검증 (#40)

단위·HTTP 테스트는 기본 `clean build`에 포함한다. `MemberProfileSetupServiceTest`는 응답 유실 후 동일 UUID 재시도, 충돌 저장 후 증명 없는 재개, 대기 닉네임 보존, 잘못된 비밀번호·이메일·계정 상태 거부, 실패 계정 다음으로의 순회를 확인한다. `GatewayMemberProfileAdapterTest`는 전용 키·본문·조회 쿼리, 201/204/409 분류, 네트워크·HTTP 장애와 잘못된 조회 응답을 검사한다. 설정 테스트는 HTTPS origin·로컬 루프백 HTTP·키 형식을 검사한다.

외부 저장소 테스트는 위의 격리 MySQL·Redis 준비 절차를 따른다. V1~V3를 적용하며 배포 DB에서는 실행하지 않는다. Git Bash에서 아래 환경 변수를 격리 포트·계정으로 지정한 뒤 실행한다. 비밀번호 예시는 전용 로컬 컨테이너용이다.

```bash
AUTH005_INTEGRATION_TEST=true \
AUTH005_MYSQL_URL='jdbc:mysql://127.0.0.1:33306/svc_identity?allowPublicKeyRetrieval=true&sslMode=DISABLED' \
AUTH005_MYSQL_USERNAME=auth001 AUTH005_MYSQL_PASSWORD=auth001_test_password AUTH005_REDIS_PORT=36379 \
AUTH001_TEST_MYSQL_PORT=33306 AUTH001_TEST_REDIS_PORT=36379 \
./gradlew.bat test --rerun \
  --tests '*CaregiverSignupIntegrationTests' \
  --tests '*JpaLookupIntegrationTests' \
  --tests '*MysqlLoginCredentialCommitIntegrationTests' \
  --tests '*LoginIntegrationTests'
```

2026-12-05 로컬 격리 검증: 위 네 클래스 총 27개 테스트 실행, 실패·건너뜀 0. 가입 통합 테스트의 Member는 모의 어댑터이며 MySQL·Redis는 실제 컨테이너다. JPA 테스트는 실제 MySQL 행 잠금의 동시 실행 직렬화와 로그인 조회·최종 커밋의 준비 상태 검사를 확인했다.

실제 서비스 검증은 Gateway·Member JAR와 임시 키, 루프백 포트, 별도 MySQL·Redis·MongoDB를 사용한다. 준비·종료·재실행은 [검증 실행 순서](#검증-실행-순서)를 따른다. 테스트용 가입 증명을 준비한 검증은 실제 이메일 발송 검증과 구분한다.

### 실제 로컬 연동 결과 (2026-12-05)

Auth #40 작업 코드, Member `29344e1`, Gateway 로컬 `a02a698` 작업트리에 있던 기존 실행 JAR를 사용했다. Gateway `a02a698`과 dev 머지 `dcd288c`의 `src`·`build.gradle` diff가 없음을 확인했다. Gateway JAR에 서비스 자격 검증·서비스 JWT 발급 클래스가 포함됐음을 확인했다. Gateway `dev` 머지 `dcd288c`의 개발 PC 배포 결과는 이 로컬 결과와 별개다. Eureka 대신 로컬 SimpleDiscoveryClient에 `lb://auth-service`, `lb://member-service` 인스턴스를 지정했다.

- Gateway 경유 신규 가입 201과 MySQL `COMPLETED`, Member 닉네임 대소문자 중복 조회 통과.
- Member 닉네임 충돌 409, MySQL에 남은 같은 UUID에서 증명 없이 새 닉네임으로 재개 201 통과.
- Gateway의 BFF 호출 자격으로 Auth 로그인 200, RS256 Access Token으로 프로필 GET·PATCH 200 통과.
- Gateway의 Access Token 누락·변조, Member의 잘못된 내부 JWT 서명·대상 서비스 거부 401 통과. 거부 후 프로필 값 보존 확인.
- 실제 Member JVM을 종료한 뒤 가입 202, 대기 계정 로그인 401, Member 재시작 후 자동 재시도로 같은 UUID가 `COMPLETED`로 변경됨을 확인.
- MongoDB에서 PATCH의 상태 메시지 반영과 재시도 프로필 1건, MySQL 계정 1건 확인.

검증 환경의 JVM 종료·DB 초기화 문제를 수정한 뒤 위 시나리오 전체를 한 실행에서 통과했다. 실행 JAR 잠금으로 실패한 clean은 서비스 종료 후 재실행해 통과했다.

가입 이메일 증명은 격리 Redis에 테스트용으로 준비했으며 외부 Brevo 메일 발송은 실행하지 않았다. 개발 PC 배포, Nginx HTTPS, 실제 Eureka 등록·직접 접근 제한, BFF 애플리케이션 연동과 CI는 이번 로컬 검증에 포함하지 않았다. 실제 키·토큰·개인키는 기록하지 않았다. 테스트 JVM은 종료하고 임시 개인키·JWKS는 삭제했다.

최종 JDK 17 `./gradlew.bat clean build` 통과: 262개 중 221개 실행, 41개는 외부 저장소 환경 변수 조건으로 건너뜀, 실패·오류 0. 별도 격리 실행한 위 27개 통합 테스트는 모두 실행·통과했다. `git diff --check` 통과. 이번 작업 전용 MySQL·Redis·MongoDB 컨테이너를 종료해 임시 데이터를 정리했다. 검증 시점에는 CI·배포를 실행하지 않았으며 커밋·푸시·PR을 생성하지 않았다.

### 셀프 리뷰 후속 검증: 재시도 순회 범위

순회 시작 시 최대 ID를 고정하고 범위를 마치면 커서를 초기화하도록 수정했다. 신규 대기 계정이 매 배치마다 증가해도 기존 실패 계정을 다시 시도하는지, 배치 크기와 상한 도달이 일치하는지, DB 오류 시 스케줄러가 기존 범위를 유지하는지 검사했다.

- `./gradlew.bat test --tests '*MemberProfileSetupServiceTest' --tests '*MemberProfileRetryServiceTest'`: 서비스 테스트 7개 통과, 2분 39초.
- 격리 MySQL 8.4.13에서 `AUTH001_TEST_MYSQL_PORT=33306 ./gradlew.bat test --rerun --tests '*JpaLookupIntegrationTests' --tests '*MemberProfileRetrySchedulerTest'`: JPA 7개·스케줄러 1개 통과, 건너뜀·실패 0, 37초. JPA 검사에는 순회 상한 이후에 생성된 계정이 현재 범위에서 제외되는지 확인하는 테스트를 추가했다.

### 셀프 리뷰 후속 검증: 재개 자격 선검사

이메일·활성·미삭제·미완료 조건을 먼저 검사해 재개 불가 요청에는 비밀번호 검증기를 호출하지 않도록 수정했다. 거부 시 계정 상태·닉네임이 유지되는지, 재개 가능한 대기·충돌 계정의 잘못된 비밀번호가 거부되는지, 기존 정상 재개와 가입 HTTP 계약이 유지되는지 확인했다.

- `./gradlew.bat test --tests '*MemberProfileSetupServiceTest' --tests '*CaregiverSignupServiceTest' --tests '*CaregiverSignupControllerTest'`: 55개 통과, 1분 15초.
- 최종 JDK 17 `./gradlew.bat clean build`: 267개 중 225개 실행·통과, 실패·오류 0, 외부 저장소 조건부 검사 42개 건너뜀, 2분 30초.
- 재시도 SQL 변경은 앞선 격리 MySQL 테스트에서 검증했고 컨테이너를 종료했다. 이번 후속 수정에서는 실제 Auth·Gateway·Member 전체 연동과 배포 환경 검증을 반복하지 않았다. 외부 API·JWT·DB 스키마는 변경하지 않았다.
- `git diff --check` 통과. 두 후속 수정은 기존 패키지 구조와 미추적 파일을 보존한다.

## Docker 내부 HTTP·이메일 IP 제거 검증 (#44)

2026-12-07 내 PC의 `C:\Users\G24\Desktop\dev\KJH-auth-service`, JDK 17.0.20.1에서 검증했다.

- 관련 설정·컨트롤러·서비스·OpenAPI·Gateway 어댑터 검사 57개가 통과했다. HTTP 예외의 기본 비활성화·명시적 활성화, 기존 HTTPS·루프백 허용과 모호한 origin 거부를 확인했다.
- 별도 임시 MySQL 8.4.13·Redis 8.2.11에서 `EmailVerificationIntegrationTests` 11개와 `CaregiverSignupIntegrationTests` 13개가 모두 실행·통과했다. 함께 실행한 `MemberProfileConfigTest` 21개와 `SignupEmailProofAdapterTest` 8개를 포함해 53개 통과, 건너뜀·실패·오류 0이다. 이 환경의 Flyway만 활성화했으며 실제 DB·Redis와 배포 환경 설정은 사용하지 않았다.
- 동일 IP의 31개 이메일 발송과 잘못된 본문 검증 61회가 IP 카운터를 만들지 않음을 확인했다. 이메일별 재발송 대기·시간당 발송 한도·검증 실패 한도, 전체 발송 429, 코드 HMAC·5회 실패·만료·동시 검증 일회성, 증명 보호·폐기·저장 실패와 Brevo 실패 시 기존 코드 보존을 검증했다. Brevo와 Member는 모의 처리했으며 실제 메일 발송·배포 연동 검증은 아니다.
- 실제 루프백 HTTP 서버를 사용한 설정 테스트에서 서비스 키가 지정한 요청에 전달되고 302 redirect 대상으로 전달되지 않음을 확인했다. 웹 테스트는 발송·검증·증명 폐기가 전달 IP 헤더 누락·변조·중복과 잘못된 직접 연결 IP를 무시함을 확인했다. OpenAPI의 해당 헤더·403 제거와 429·본문 제한 유지도 확인했다.
- 최종 `.\gradlew.bat clean build`가 통과했다. 278개 중 234개 실행·통과, 외부 저장소 조건으로 44개 건너뜀, 실패·오류 0이다. 이 중 이메일·가입 통합 24개는 위 별도 격리 실행에서 통과했다. 나머지 저장소·로그인 조건부 검사는 이번 실행 범위에 포함하지 않았다.

통합 검사는 내 PC의 저장소 루트에서 기존 [테스트 전용 환경](#보호자-회원가입-통합-테스트-auth-005)을 준비한 뒤 `AUTH005_INTEGRATION_TEST=true`와 `AUTH006_INTEGRATION_TEST=true`로 실행했다. 이메일 통합 검사에도 같은 격리 MySQL·Redis 접속 정보를 적용하고 테스트용 Flyway를 활성화했다. 실제 `.env` 대신 존재하지 않는 테스트 설정 경로를 명시했다.

```powershell
.\gradlew.bat test --rerun --tests '*EmailVerificationIntegrationTests' --tests '*CaregiverSignupIntegrationTests' --tests '*MemberProfileConfigTest' --tests '*SignupEmailProofAdapterTest'
```

검사 종료 후 이번 작업의 임시 컨테이너 두 개를 정리했다. 배포 서버의 실제 Gateway 내부 주소·네트워크 격리·서비스 키 주입·닉네임 조회·초기 프로필 생성과 외부 BFF 로그인은 검증하지 않았다. 검증 시점에는 Compose·배포 워크플로 변경, 배포, 커밋·푸시를 수행하지 않았다.

### PR #46 리뷰 반영: 전체 검증 요청 제한

2026-12-07 내 PC, JDK 17에서 IP를 사용하지 않는 전체 검증 한도를 추가 검증했다. 기본 최근 1분 600회이며 공유 Redis 키 하나로 원자적으로 계산한다. 본문 검사·MySQL 조회·이메일별 실패 키 생성 전에 적용하고, 한도 초과는 429와 Retry-After, Redis 장애·결과 부재는 503으로 차단한다. 직접 Auth HTTP 호출에도 적용하며 0 이하 설정은 거부한다.

- 관련 웹·서비스·Redis 어댑터·OpenAPI 검사 36개가 실행·통과했다. 정상·잘못된 본문 모두 전체 한도·장애 처리가 본문 검사와 이메일 조회보다 먼저 적용됨을 확인했다.
- 격리 MySQL 8.4.13·Redis 8.2.11에서 이메일 인증 통합 12개·가입 통합 13개, 총 25개가 건너뜀·실패 없이 통과했다. 서로 다른 미발급 이메일로 전체 한도까지 요청한 뒤 다음 요청이 DB 조회·이메일별 키 생성 없이 차단되고, 전체 키의 항목 수가 600 이하·TTL이 60초 이하이며 만료 후 요청을 다시 처리함을 검증했다. 이메일별 실패·코드·증명 회귀 검사도 유지했다. 전용 컨테이너 두 개는 종료 후 정리했다.
- 최종 `.\gradlew.bat clean build` 통과: 285개 중 240개 실행·통과, 외부 저장소 조건부 검사 45개 건너뜀, 실패·오류 0이다. 이메일·가입 통합 25개는 위 별도 실행 결과와 구분한다. 배포 서버·실제 Gateway·Member·Brevo 연동과 나머지 조건부 저장소·로그인 검사는 실행하지 않았다.

## 세션·로그아웃 검사 (#56)

내 PC에서 JDK 17·Gradle Wrapper로 실행한다. `LoginSessionTest`는 서명·자격 증명 재확인·Redis 실패 시 토큰 미반환과 세션 ID·만료 응답을 검증한다. `RsaJwtSessionTest`는 실제 RS256 서명과 sub·sid·exp를 확인한다. `SessionControllerTest`는 호출 키·교체·중복 헤더·경로 변형·본문 제한·토큰 형식·UUID·오류 및 no-store를 확인한다. `SessionConfigurationTest`는 기능 활성화와 전용 키 누락 시 시작 거부를 확인한다.

`RedisSessionStoreAdapterTest`는 `AUTH_SESSION_TEST_REDIS_URI`를 명시한 경우에만 실행한다. 반드시 전용 테스트 Redis를 지정한다. 기존 데이터의 전체 삭제는 하지 않지만 테스트용 세션 키를 생성한다. 로그인·교체·로그아웃·TTL·충돌·부재·만료·8개 동시 로그인·이전 로그아웃과 새 로그인 경합·저장소 장애를 실제 Redis에서 검증한다.

내 PC PowerShell에서 전용 Redis를 준비한 뒤 실행한다.

```powershell
$env:AUTH_SESSION_TEST_REDIS_URI = 'redis://127.0.0.1:<테스트포트>'
.\gradlew.bat clean build --no-daemon
```

기본 CI에서는 위 환경변수가 없으면 Redis 검사만 건너뛴다. 테스트용 Access Token 수명은 현재 24시간이며 로그아웃은 그 수명에 의존하지 않는다. Gateway·BFF·실제 배포 환경과 MySQL 연동은 이 검사 범위에 포함하지 않는다.

2026-12-09 내 PC의 격리 Redis 8.2.11에서 `clean build`를 실행했다. 39개 실행·통과, 건너뜀·실패·오류 0이다. 검증 후 전용 컨테이너를 정리했다. 기존 테스트 파일과 의존성이 제거된 최신 dev를 기준으로 이번 검사만 추가했으며, 과거 문서의 전체 테스트 수와 구분한다.

### #57 배포 리뷰 회귀 검사

개발 `deploy/test-dev-preflight.ps1` 13개와 운영 `deploy/test-prod-cleanup.sh` 17개를 실행했다. 합성 키와 모의 Docker·SSH·SCP로 실제 워크플로 본문을 검사했다. 키 누락·짧음·길이 초과·공백·비 ASCII·잘못된 이전 키·불리언 오류·키 교체·비활성화·32/256자 경계와 Compose 설정 오류의 교체 전 중단을 확인했다. 기존 업로드·SSH·원격 정리 실패 검사도 유지했다. 실제 운영 배포·Secrets 등록·Gateway 호출은 실행하지 않았다.

### #57 재리뷰: 환경 파일 특수문자 보존

운영 워크플로는 백슬래시·큰따옴표·달러 기호를 이스케이프한 큰따옴표 값으로 환경 파일을 작성한다. 운영 회귀 검사 21개에서 실제 Docker Compose 파서로 생성된 파일을 읽고 키를 비교한다. 현재·이전 키의 끝 백슬래시, 허용 ASCII 전체, 변수 확장처럼 보이는 문자열을 검증한다. 기본값과 끝 백슬래시 두 사례는 실제 컨테이너 환경 모델과 여러 줄 합성 PEM·JWKS도 비교한다. 개발 회귀 검사 13개도 유지하며 실제 배포와 Secrets 접근은 수행하지 않는다.

## 아이디 찾기 검사 (#60)

`LoginIdRecoveryServiceTest`와 `LoginIdRecoveryControllerTest`는 가짜 계정 조회·메일 발송·요청 제한으로 정규화, 미등록·대상 외 계정의 미발송, 발송 실패의 동일 응답, 요청 제한의 선적용, Retry-After, 입력·본문 경계와 저장소 장애를 확인한다. `BrevoLoginIdEmailSenderTest`는 모의 HTTP 서버로 수신자·평문 아이디 안내·발송 접수 확인과 외부 오류 변환을 검증한다. `RedisRecoveryRequestLimiterTest`와 `MysqlRecoveryAccountLookupTest`는 모의 저장소로 전용 키·한도 전달과 장애 시 차단·예외 원인 보존을 검증한다.

JDK 17에서 `.\gradlew.bat test --tests com.kjh.auth.recovery.* --tests com.kjh.auth.account.adapter.out.mysql.MysqlRecoveryAccountLookupTest`로 실행한다. 이 검사에는 실제 MySQL 쿼리·계정 상태 필터, Redis Lua 실행·시간 경계·동시 요청, 실제 Brevo 전달·Gateway 공개 경로 검증을 포함하지 않는다. 모의 테스트를 실제 저장소 통합 검증으로 해석하지 않는다.

2026-12-09 JDK 17·Gradle Wrapper에서 `--offline --no-daemon clean build`와 테스트 경고 정리 후 `--offline --no-daemon build`를 실행해 통과했다. 전체 70개 중 62개 실행·통과, 기존 외부 Redis 조건부 검사 8개 건너뜀, 실패·오류 0이다. 이번 아이디 찾기 신규 검사 31개는 모두 실행·통과했다. 실제 MySQL·Redis·Brevo·Gateway 통합 검증은 수행하지 않았다.

## 로그아웃 OpenAPI 응답 비교 (#58)

`LogoutOpenApiContractTest`는 외부 DB·Redis·배포 설정 없이 임의 로컬 포트에서 실제 컨트롤러·내부 키 필터·전역 오류 처리기·springdoc을 실행한다. 세션 종료 유스케이스만 합성 성공·저장소 장애·예상 밖 예외로 대체한다.

200·400(필드 오류/잘못된 JSON)·403·413·415·503·500의 실제 JSON과 생성된 OpenAPI 예시를 비교하고, 실제 및 문서의 no-store를 검사한다. 정수 상수 200·null data·details의 선택성, 로그인 기능 비활성 상태에서도 같은 문서가 생성되는지, 공통 EmptySuccess 정의가 유지되는지도 확인한다. 총 10개 검사이며 실제 배포 서버·Gateway/BFF·Redis 장애를 직접 검증하는 검사는 아니다.

2026-12-09 내 PC에서 `clean build`가 통과했다. 총 49개 중 41개 실행·통과, Redis 환경변수 조건으로 8개 건너뜀, 실패·오류 0이다. 새 계약 검사 10개는 모두 실행했다.

#60 PR 생성 후 최신 dev의 #58 로그아웃 명세 변경을 병합했다. 테스트 문서 충돌은 양쪽 기록을 보존해 해결했다. JDK 17에서 `--offline --no-daemon clean build` 통과: 전체 80개 중 72개 실행·통과, Redis 조건부 8개 건너뜀, 실패·오류 0이다. 실제 외부 서비스 통합 검증 범위는 위 #60 기록과 같다.

## 아이디 찾기 실제 저장소 회귀 검사 (#60 리뷰 반영)

`MysqlRecoveryAccountLookupIntegrationTest`는 운영과 같은 Flyway V1~V3를 적용한 MySQL에서 실제 JPA Repository와 JPQL을 실행한다. 활성·미삭제 계정은 프로필 `COMPLETED`·`PENDING`·`NICKNAME_CONFLICT`와 무관하게 조회하고, 정지·탈퇴·계정 대기·삭제·비밀번호 null/빈 문자열·로컬 자격 증명 부재·다른 이메일은 조회하지 않는지 확인한다. 각 검사는 트랜잭션을 롤백한다.

`RedisRecoveryRequestLimiterIntegrationTest`는 실제 Redis에서 운영 어댑터와 Lua를 실행한다. 이메일 60초 간격, 5번째 허용·6번째 차단, 최근 1시간 경계에서 오래된 요청 제거, TTL과 만료 후 재허용, 전체 100번째 허용·101번째 차단 및 1분 경계, 같은 이메일 8개 동시 요청 중 정확히 1개 허용과 전체 120개 동시 요청 중 정확히 100개 허용을 검증한다. Redis TIME을 기준으로 과거 score를 준비해 1분·1시간 대기를 피한다. 만료 검사는 테스트 키의 TTL만 50ms로 줄인다.

새 라이브러리는 필요하지 않다. 두 클래스는 아래 환경변수가 있을 때만 실행한다. MySQL은 로컬 `auth_recovery_test` DB만, Redis는 로컬 DB 15만 허용한다. 반드시 전용 컨테이너를 사용한다. 테스트는 Flyway 스키마를 생성하고 Redis의 아이디 찾기 전역 키를 초기화한다. 운영·공유 개발 저장소를 지정하지 않는다. Redis는 테스트가 만든 키만 제거하며 FLUSHDB/FLUSHALL을 사용하지 않는다.

PowerShell에서 일회용 컨테이너와 환경변수를 준비한다. 아래 비밀번호는 테스트 전용 예시다.

```powershell
docker run -d --rm --name auth-recovery-review-mysql -p 127.0.0.1:13361:3306 -e MYSQL_ROOT_PASSWORD=recovery-test-only -e MYSQL_DATABASE=auth_recovery_test mysql:8.4.13
docker run -d --rm --name auth-recovery-review-redis -p 127.0.0.1:16391:6379 redis:8.2.11
# MySQL 초기화가 끝난 뒤 실행한다.
$env:AUTH_RECOVERY_TEST_MYSQL_URL = "jdbc:mysql://127.0.0.1:13361/auth_recovery_test?allowPublicKeyRetrieval=true&useSSL=false"
$env:AUTH_RECOVERY_TEST_MYSQL_USER = "root"
$env:AUTH_RECOVERY_TEST_MYSQL_PASSWORD = "recovery-test-only"
$env:AUTH_RECOVERY_TEST_REDIS_URI = "redis://127.0.0.1:16391/15"
.\gradlew.bat clean build
# 실행 결과를 확인한 뒤 전용 컨테이너를 정리한다.
docker stop auth-recovery-review-mysql auth-recovery-review-redis
Remove-Item Env:AUTH_RECOVERY_TEST_MYSQL_URL, Env:AUTH_RECOVERY_TEST_MYSQL_USER, Env:AUTH_RECOVERY_TEST_MYSQL_PASSWORD, Env:AUTH_RECOVERY_TEST_REDIS_URI
```

실제 Brevo 전달과 Gateway·프런트엔드 연동은 이 검사에 포함하지 않는다. 기본 환경에서 조건부 검사가 건너뛰어지는 결과와 실제 저장소를 지정해 실행한 결과를 구분한다.

2026-12-09 격리 MySQL 8.4.13·Redis 8.2.11에서 JDK 17·Gradle Wrapper `--offline --no-daemon clean build`를 실행해 통과했다. 신규 MySQL 11개·Redis 7개 통합 검사 18개 모두 실행·통과했고 건너뜀·실패·오류가 없다. 전체 98개 중 90개 실행·통과, 별도 환경변수가 필요한 기존 세션 Redis 검사 8개 건너뜀, 실패·오류 0이다. 실제 Brevo 전달·Gateway 연동은 실행하지 않았다.

### 빈 아이디·아이디 찾기 OpenAPI 회귀 검사 (#60 추가 리뷰 반영)

`MysqlRecoveryAccountLookupIntegrationTest.emptyLoginIdIsNotRecoverable`는 DB 제약상 허용되는 빈 아이디와 유효한 비밀번호 해시를 넣어 실제 JPA 조회에서 발송 대상이 제외되는지 확인한다. `LoginIdRecoveryOpenApiContractTest`는 기존 로그아웃 계약 검사처럼 임의 로컬 포트의 실제 컨트롤러·전역 오류 처리기·springdoc을 실행하고 복구 유스케이스만 테스트 대역으로 바꾼다.

202·429·503의 실제 JSON·Content-Type·Cache-Control과 생성된 OpenAPI 예시·미디어 타입·헤더를 대조하고, 429 Retry-After와 202 전용 스키마의 정수 상수·필수 data.message·문자열 타입을 검사한다. `.\gradlew.bat test --tests com.kjh.auth.config.LoginIdRecoveryOpenApiContractTest`로 외부 DB·Redis·Brevo 없이 실행한다. MySQL 사례는 위 전용 컨테이너·환경변수를 사용한다.

2026-12-09 수정 전 빈 아이디 MySQL 검사 1개와 OpenAPI 계약 검사 4개의 실패를 재현했다. 수정 후 격리 MySQL 8.4.13·Redis 8.2.11 및 JDK 17에서 `--offline --no-daemon clean build` 통과: 전체 103개 중 95개 실행·통과, 기존 세션 Redis 조건부 검사 8개 건너뜀, 실패·오류 0이다. MySQL 12개·Redis 7개·아이디 찾기 OpenAPI 4개 검사는 모두 실행·통과했다. 테스트 계정·Redis 키가 남지 않은 것을 확인했다. 실제 Brevo 전달·Gateway 연동은 수행하지 않았다.

## 비밀번호 재설정 인증번호 요청 (#62)

`PasswordResetServiceTest`는 계정 매칭, 발송 순서, HMAC 결합, 불일치·발송/저장 장애의 동일 접수와 정리를 검증한다. `PasswordResetControllerTest`는 입력·202·429와 파싱 전 전체 요청 제한을 검증한다. `BrevoPasswordResetEmailSenderTest`는 메일 본문·수신자·공급자 승인/오류를 검사한다. 기존 MySQL 복구 통합 검사에 아이디·이메일 동시 매칭과 대소문자·계정 상태·비밀번호 부재 검사를 추가했다. `RedisPasswordResetCodeStoreIntegrationTest`는 발송 후 활성화·5분 TTL·예약 만료·이전 요청의 정리 격리를 실제 Redis에서 확인한다. 기존 `AUTH_RECOVERY_TEST_*` 전용 저장소 환경변수와 실행 안전 조건을 그대로 사용한다.

#62 인증번호 검증 검사는 코드와 계정·아이디·이메일 결합, 잘못된 입력의 동일 오류, 256비트 토큰 발급과 해시 저장, 실제 Redis의 만료·5회 실패 폐기·시간당 실패 제한·이전 권한 폐기와 8개 동시 검증 중 1개 성공을 확인한다. `PasswordResetOpenApiContractTest`는 실제 HTTP·springdoc에서 발송/검증 경로·필수 필드·응답 상태와 검증 토큰 응답의 JSON·no-store를 확인한다.

#62 PasswordResetFlowIntegrationTest는 실제 MySQL·Redis·Argon2id와 운영 어댑터로 발송→검증→변경, 기존/새 비밀번호 로그인, 기존 세션 전체 종료·다른 계정 보존, 토큰 재사용, 8개 동시 변경 중 1개 성공, 세션 장애 롤백, DB 커밋 실패 후 비밀번호 보존, 인증 후 이메일·정지·탈퇴·삭제 변경 거부, 재설정과 겹친 이전 비밀번호 로그인 종료를 검증한다. 기존 AUTH_RECOVERY_TEST_* 전용 저장소 환경변수·안전 제한을 사용한다. PasswordPolicyTest와 서비스 검사는 Unicode 길이·공백·제어 문자·단독 surrogate·NFC·확인 값·아이디 일치 거부, 입력 오류 시 토큰 보존과 해싱 실패를 확인한다. PasswordResetConfigTest는 JWT 비활성 모드의 시작 호환성과 세션 종료 수단 부재 시 변경 거부를 검사한다. OpenAPI 검사는 3개 API·필수 필드·실제 HTTP 응답을 확인한다.

2026-12-09 #62 최종 검증: 격리 MySQL 8.4.13·Redis 8.2.11, JDK 17·Gradle Wrapper에서 `--offline --no-daemon clean build` 통과. `AUTH_RECOVERY_TEST_*`와 `AUTH_SESSION_TEST_REDIS_URI`를 지정해 조건부 검사도 실행했다. 실제 Brevo 전달·Gateway·프런트엔드·배포 검증은 수행하지 않았다.

### #62 PR #63 리뷰: 이전 로그인의 정상 세션 교체 방지

PasswordResetFlowIntegrationTest.staleLoginCannotReplaceNewPasswordSessionAfterReset은 A의 첫 DB 검증 완료 → 비밀번호 재설정 → 새 비밀번호 로그인 B 완료 → A 재개 순서로 실제 MySQL·Redis 요청을 교차 실행한다. 수정 전 B의 상태가 ACTIVE 대신 SESSION_REPLACED가 되어 실패했다. 수정 후 A는 세션 생성 전에 거부되고 B는 ACTIVE를 유지해야 한다. LoginSessionTest는 변경된 저장 포트, 재해시된 해시 사용, 세션 생성 후 DB 커밋 오류의 정리와 원래 오류 보존을 검증한다.

2026-12-09 리뷰 수정 검증: 위 회귀 검사 1개의 수정 전 실패를 확인한 뒤 관련 로그인·재설정 집중 검사와 전체 --offline --no-daemon clean build를 통과했다. 격리 MySQL 8.4.13·Redis 8.2.11, JDK 17에서 전체 177개 실행·통과, 실패·오류·건너뜀 0이다. 실제 Brevo·Gateway·프런트엔드·배포는 검증하지 않았다.

## 회원탈퇴 검증 (#64)

- WithdrawalServiceTest·RsaJwtVerifierTest(#82에서 JwtWithdrawalIdentityAdapterTest를 이동)·WithdrawalRegionTest: JWT 위조·만료·issuer/audience·신원 누락, 비활성 세션, 비밀번호 불일치·NFC·상한, 소셜 전용 계정 거부, 주소 상세정보 제거·해석 실패 및 예약 이메일 도메인을 검사한다.
- WithdrawalFlowIntegrationTest: 실제 MySQL·Redis·Argon2id로 익명화·원본 행/키/성별/생년월일/유형 보존, 이메일·아이디 재사용과 새 UUID 분리, 여러 탈퇴 계정의 동일 닉네임, 중복 및 8개 동시 요청 중 1회 성공, Redis 장애 롤백, DB 커밋 실패 후 원본 DB 보존·종료된 세션 미복구를 확인한다. 이전에 검증한 로그인과 잠금을 잡은 동시 로그인, 탈퇴 후 프로필 재생성 방지도 검사한다.
- WithdrawalCleanupServiceTest·MemberWithdrawalHttpTest: 영속 대기 재조회·재시작, 순회 상한과 실패 항목 재시도, 204 이후 DB 확인 저장 실패, 동일 UUID DELETE·전용 서비스 키, 200/202/404/409/503을 완료로 오인하지 않는 동작을 검사한다. HTTP 검사는 운영과 같은 JDK 클라이언트를 사용한다.
- WithdrawalOpenApiContractTest: 실제 HTTP·springdoc에서 필수 password·Bearer 헤더, 추가 계정 ID 거부, 200/400/401/409/413/415/503 응답, no-store, 성공 JSON의 code=200·data=null, JWT 비활성 모드 404를 확인한다.

2026-12-09 최종 검증: JDK 17, 격리 MySQL 8.4.13·Redis 8.2.11에서 Gradle Wrapper --offline --no-daemon clean build 통과. 전체 218개 실행·통과, 실패·오류·건너뜀 0. #64 관련 41개를 포함한다. AUTH_RECOVERY_TEST_MYSQL_URL·AUTH_RECOVERY_TEST_MYSQL_USER·AUTH_RECOVERY_TEST_MYSQL_PASSWORD·AUTH_RECOVERY_TEST_REDIS_URI 및 AUTH_SESSION_TEST_REDIS_URI를 전용 로컬 저장소로 지정했다. 기존 검사와 같은 auth_recovery_test 스키마와 Redis DB 15 안전 제한을 사용하며 운영 저장소는 사용하지 않았다.

실제 Member #27의 프로필 비노출·관계 정리·tombstone과 Gateway의 기존 Access JWT 거부, BFF 쿠키·세션 정리, 실제 메일 전달·배포는 검증하지 않았다. Member 내부 DELETE는 Auth 측 계약 테스트까지 완료했으며 실제 연동 완료를 의미하지 않는다.

## 본인 계정 수정 검증 (#85)

- `UpdateMyAccountCommandTest`는 가입 규칙 재사용, Unicode 성명 정규화·길이 경계, 연락처 형식, 주소 길이·공백, 빈 변경과 개인정보 `toString` 비노출을 확인한다.
- `MyAccountServiceTest`는 조회 회귀와 함께 수정 대상의 JWT 주체 고정, 잘못된 토큰·모든 비활성 세션·Redis 장애 시 수정 미호출, 저장소의 인증·장애 오류 보존을 확인한다.
- `MyAccountOpenApiContractTest`는 실제 HTTP·springdoc에서 PATCH의 200·400·401·413·415·503·500, 미허용 필드·null·빈 요청·타입 오류, 정규화·미전달 값 보존, 단일 Bearer 헤더·본문 16 KiB 경계·no-store·JWT 비활성 모드 404와 OpenAPI 예시·스키마를 비교한다. 유스케이스는 테스트 대역이며 실제 DB 검증은 아래와 구분한다.
- `WithdrawalFlowIntegrationTest`는 기존 전용 `AUTH_RECOVERY_TEST_*` MySQL·Redis 환경에서 전체·부분 수정 후 재조회, 범위 밖 필드·다른 계정 보존, 소셜 계정의 미등록 정보 입력, 없는·정지·삭제·탈퇴 계정 거부, flush 후 조회 실패·커밋 실패의 전체 롤백을 검증한다. 실제 행 잠금에서 동시 부분 수정과 수정·탈퇴의 양쪽 선행 순서를 실행해 변경 유실·익명화 복구가 없는지 확인한다.

집중 검사는 `.\gradlew.bat --offline --no-daemon test --tests com.kjh.auth.account.application.service.* --tests com.kjh.auth.config.MyAccountOpenApiContractTest`로 실행한다. 실제 저장소 검사는 위 기존 일회용 MySQL `auth_recovery_test`·Redis DB 15 안전 제한을 유지하며 `AUTH_SESSION_TEST_REDIS_URI`도 같은 전용 Redis에 지정한다. 프론트·BFF·실제 Gateway·배포 검증은 별도다.

수정·탈퇴 경합 검사는 두 트랜잭션의 MySQL 연결 ID를 기록하고, 별도 JDBC 연결에서 `performance_schema.data_lock_waits`·`threads`를 조회한다. 두 번째 연결이 첫 번째 연결의 잠금을 실제로 기다리는 것을 확인한 뒤에만 첫 트랜잭션을 진행한다. 대기 없이 요청이 완료되거나 10초 안에 대기를 관측하지 못하면 실패한다. 테스트 계정에는 두 performance_schema 테이블의 조회 권한이 필요하며, 위 일회용 MySQL의 root 계정을 사용할 수 있다.

2026-12-13 최종 검증: JDK 17, 일회용 MySQL 8.4.13·Redis 8.2.11에서 `AUTH_RECOVERY_TEST_*`와 `AUTH_SESSION_TEST_REDIS_URI`를 지정한 `.\gradlew.bat --offline --no-daemon clean build` 통과. 전체 321개 실행·통과, 실패·오류·건너뜀 0이다. 이 중 계정 서비스 17개·수정 입력 13개·HTTP/OpenAPI 33개·탈퇴 및 계정 저장 통합 19개를 실행했다. 테스트 대역의 Spring Data 프록시 처리와 기존 탈퇴 주소 축약 규칙에 대한 기대값을 수정한 뒤 전체 검증을 다시 수행했다. 일회용 컨테이너 2개는 종료·삭제했다. 실제 Gateway·BFF·프론트 연동과 배포는 검증하지 않았다.

2026-12-13 PR #86 셀프 리뷰 후속 검증: 두 트랜잭션의 실제 MySQL 잠금 대기를 확인하도록 경합 검사를 강화했다. 일회용 MySQL 8.4.13·Redis 8.2.11에서 `.\gradlew.bat --offline --no-daemon clean test --tests com.kjh.auth.account.adapter.out.mysql.WithdrawalFlowIntegrationTest bootJar` 통과. 수정 선행·탈퇴 선행 두 경우를 포함해 19개 실행·통과, 실패·오류·건너뜀 0이며 JAR 패키징도 성공했다. 운영 코드는 변경하지 않았으며 전체 테스트는 재실행하지 않았다. 일회용 컨테이너 2개를 정리했다.

## 본인 계정 조회 검증 (#82)

- MyAccountServiceTest: 토큰 주체 계정만 조회, 잘못된 Access JWT, ACTIVE가 아닌 세션 상태별 401과 계정 미조회, 정지·탈퇴 계정 401, 세션 저장소 장애 503, 결과 `toString`의 개인정보 비노출을 검사한다.
- MyAccountOpenApiContractTest: 실제 HTTP·springdoc에서 200, 401(헤더 누락·중복·Bearer 아님·토큰 오류), 503, 500 응답이 문서 예시와 일치하는지, no-store, 소셜 계정 nullable 필드 명세, JWT 비활성 모드 404를 확인한다.
- WithdrawalFlowIntegrationTest: 실제 MySQL에서 활성 계정 조회와 탈퇴 후 미조회, 없는 UUID 미조회, `login_credential` 행이 없는 계정의 `loginId` null을 확인한다.
- RsaJwtVerifierTest: 탈퇴와 조회가 함께 쓰는 공용 검증기의 서명·만료·issuer·audience·신원 클레임 검사를 확인한다.

2026-12-13 검증: JDK 17, 일회용 MySQL 8.4.13·Redis 8.2.11 컨테이너에서 `AUTH_RECOVERY_TEST_*`와 `AUTH_SESSION_TEST_REDIS_URI`를 지정해 Gradle Wrapper `test` 통과. 전체 267개 실행·통과, 실패·오류·건너뜀 0. Gateway의 `Authorization` 전달과 BFF·프론트엔드 연동은 검증하지 않았다.
