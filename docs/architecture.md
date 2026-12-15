# 인증 서비스 아키텍처

이 문서는 서비스 책임, 패키지 배치와 의존 방향을 설명한다. 파일을 생성·이동하거나 서비스 경계를 변경할 때 확인한다. 실행 설정은 [README](../README.md)를 따른다.

## 확정된 구성

- MSA에서 Auth Service와 User Service를 별도로 둔다. Auth Service 내부에는 헥사고날 아키텍처를 적용한다.
- MySQL 영속성에는 Spring Data JPA를 사용한다. 엔티티와 Repository는 출력 어댑터에 두고 애플리케이션 포트를 통해 접근한다. 도메인과 포트에는 JPA 타입을 노출하지 않는다. 테스트 데이터 준비·정리와 DB 결과 검증에는 JDBC를 사용할 수 있다. 결정 배경은 [JPA 전환 ADR](adr/0002-use-jpa-for-mysql.md)을 따른다.
- Auth Service는 로그인 정보를 관리한다. svc_identity의 user_profile은 초기 가입 닉네임과 사용자 유형을 관리한다. 현재 닉네임·유일성·프로필은 Member Service가 관리한다.
- Auth Service는 로그인에 성공한 호출자에게 JWT를 발급한다. Gateway가 보호 요청의 JWT를 검증하고 사용자 ID를 대상 서비스에 전달하며, 대상 서비스는 접근 권한을 판단한다. Gateway 구현과 연동 방식은 별도 작업이다.

## 헥사고날 패키지 구조

관련 코드를 `signup`, `login`, `recovery`, `account`, `common` 기능과 공유 책임별로 나누고 각 기능 안에서 헥사고날 의존 방향을 유지한다. 아래 트리는 책임과 계층을 보여 주는 예시다.

```text
com.kjh.auth
├── AuthApplication.java
├── signup                       # 회원가입과 가입 이메일 인증
│   ├── domain
│   ├── application
│   │   ├── port
│   │   │   ├── in
│   │   │   └── out
│   │   └── service
│   └── adapter
│       ├── in
│       │   └── web
│       └── out
├── login                        # 로그인과 토큰 발급
│   ├── application
│   │   ├── port
│   │   │   ├── in
│   │   │   └── out
│   │   └── service
│   └── adapter
│       ├── in
│       │   └── web
│       └── out
├── account          # 여러 기능이 사용하는 계정 책임
├── common           # 여러 기능이 사용하는 공통 책임
└── config           # 애플리케이션 공통 설정
```

트리는 계층과 의존 방향을 보여 주는 예시다. 각 기능 안에는 실제 코드가 있는 패키지만 만든다. 예를 들어 가입 컨트롤러는 `signup/adapter/in/web`, 가입 유스케이스는 `signup/application/service`에 둔다. 테스트는 검증 대상의 운영 패키지에 맞춰 배치한다.

여러 기능에서 사용하는 계정 모델은 `account/domain`에 둔다. 가입·로그인 전용 포트와 유스케이스는 각 기능의 `application`에 둔다. `account/application`은 공통 계정 유스케이스가 필요할 때 만든다.

공유 계정 모델과 JPA 저장 모델은 `account/domain`과 `account/adapter/out/mysql`에 둔다. 로그인 토큰 발급·저장과 JWKS는 `login`에 둔다. 공통 웹 응답·오류 처리와 비밀번호 해싱 포트·어댑터는 `common`에 둔다. 가입 입력 검증은 `signup/domain`에 두고, 가입과 로그인에서 함께 사용하는 비밀번호 정규화는 `account/domain`에 둔다. 특정 기능에서만 쓰는 코드를 미리 공통 패키지로 옮기지 않는다. 여러 계층의 Bean 조립은 최상위 `config`에 두고, 단일 어댑터 전용 설정은 해당 어댑터에 둔다. 파일을 이동할 때는 컴포넌트·JPA 검색과 접근 제한, 테스트 영향을 함께 확인한다.

| 패키지 | 책임 |
| --- | --- |
| `domain` | 도메인 모델과 불변식을 관리한다. |
| `application/port/in`, `application/port/out` | 입력 포트는 유스케이스와 입출력 DTO를, 출력 포트는 저장소·해싱·토큰 등 외부 기능 계약을 정의한다. |
| `application/service` | 입력 포트를 구현하고 전제조건과 순서를 조율한다. 원자적 작업은 출력 포트에 요청한다. |
| `adapter/in/web` | HTTP 검증·변환을 맡고 입력 포트를 호출한다. |
| `adapter/out` | 출력 포트를 구현한다. MySQL은 영속성, Redis는 임시 상태와 요청 제한, crypto는 해싱·토큰, email은 발송을 맡는다. |

소스 코드 의존성은 바깥에서 안쪽으로 향한다.

- 도메인은 JDK와 기술 독립적인 도메인 타입만 사용한다. `application`, `adapter`, 설정, Spring·JPA·Jackson·외부 SDK에 의존하지 않는다.
- 애플리케이션은 JDK·도메인·내부 모델·포트를 사용하며 구체 어댑터나 웹·영속성 구현 타입에 의존하지 않는다.
- 입력 어댑터는 출력 어댑터를 직접 참조하지 않는다.

클래스명과 변환 기준은 [코드 컨벤션](conventions.md)을 따른다.

### 보호자 가입의 트랜잭션 경계

- `CaregiverSignupService`는 Redis에서 가입 증명 처리권을 확보하고 저장 포트에 계정과 저장에 필요한 값, 비밀번호 해시를 전달한다. 새 계정은 `ACTIVE`, `CAREGIVER`, 약관 동의 상태로 시작한다.
- `CaregiverAccountStoreAdapter`는 `account`, `login_credential`, `user_profile`을 독립된 MySQL 트랜잭션에 저장한다. 저장 포트는 커밋이 완료된 뒤 정상 반환한다.
- Redis 증명값은 MySQL 커밋 후 소비하고 Member 프로필을 준비한다. 처리권·재시도·장애 처리는 [보호자 가입 트랜잭션](database.md#보호자-가입-트랜잭션-auth-005)을 따른다.

이 경계는 현재 보호자 가입 구현을 설명한다. 다른 유스케이스의 트랜잭션 실행 위치와 전파 방식은 해당 작업의 원자성 요구에 따라 검토한다.

## 서비스 경계와 미결정 사항

| 책임 | 제안 |
| --- | --- |
| 인증 수단 확인 | 인증 서비스가 자격 증명 검증과 인증 결과를 담당한다. |
| 세션 또는 토큰 수명 | 인증 서비스가 발급, 갱신, 폐기 결과를 관리한다. Gateway에서 요청의 JWT를 검증한다. Refresh Token Rotation과 재사용 탐지, 로그아웃·새 로그인 시 Access Token 즉시 차단은 결정된 후속 정책이며 아직 구현되지 않았다. 상세 방향은 아래 연동 결정과 후속 작업을 따른다. |
| 리소스 접근 | 각 리소스 서비스가 해당 서비스의 소유권과 업무 권한을 검사한다. 공통 권한의 원본과 전달 방식은 호출자와 함께 결정한다. |
| 상태 변경 | 갱신·종료가 같은 세션에서 경합할 때의 우선순위와 원자적 변경을 보장할 저장 경계를 저장 구조 설계 시 합의한다. |

## Gateway·BFF 연동 결정과 후속 작업

아래는 합의한 목표 구성이다. Auth 경로와 Eureka 등록 설정은 구현했으며 JWT·BFF 연동 및 세션 기능은 후속 작업이다.

- 브라우저는 Vercel의 Next.js BFF를 거쳐 AWS Gateway에 접속한다. Gateway는 외부 `/auth-service/api/auth/**`에서 서비스명 접두사를 제거해 Auth Service의 `/api/auth/**`로 라우팅한다. 기존 `/api/v1/auth/**` 직접 호출처는 없으며 기존 경로는 제거했다.
- Gateway는 로그인, 가입, 가입 이메일 인증, 로그인 아이디·닉네임 중복 확인을 Access Token 없이 허용한다. 다른 보호 요청은 Auth Service의 RS256 JWT를 신뢰하는 JWKS로 검증하고 `iss`, `aud`, 만료를 확인한다. JWKS는 Auth Service의 `/.well-known/jwks.json`에서 제공하며 Gateway는 신뢰된 내부 연결로 조회한다. 현재 Gateway의 인증 API 라우트는 이 경로를 포함하지 않으므로 조회 경로와 주소 설정은 후속 작업이다. 클라이언트가 보낸 신원·권한 헤더는 제거하며 검증한 `sub`를 전달한다. 내부 서비스는 Gateway 우회 접근을 차단하고 자체 권한을 검증한다.
- BFF와 Gateway의 HTTPS·서버 간 인증은 해당 구현에서 다룬다. Auth 로그인은 [로그인 호출 계약](api.md#로그인-ip-전달)을 따르며 Gateway의 접근 제한 변경은 별도 작업이다. AUTH-006의 IP 전달 계약은 유지한다.
- Gateway는 Eureka의 `auth-service`를 조회한다. Auth Service는 같은 서비스 이름으로 `docker` 프로필에서 Eureka에 등록하며 기본·`local` 실행에서는 등록하지 않는다. 등록 서버는 `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE`, Gateway가 접근할 호스트는 `EUREKA_INSTANCE_HOSTNAME`, 포트는 `SERVER_PORT`로 주입한다. Auth는 다른 서비스를 조회하지 않으므로 registry fetch를 비활성화한다. 실제 서버의 새 인스턴스 `UP` 등록과 Gateway 접근은 배포 후 검증한다.
- BFF는 브라우저에 BFF가 별도로 생성한 세션 ID 쿠키만 제공하고 토큰은 기존 Redis에 보관한다. 세션은 비활동 만료 없이 로그인부터 최대 7일 유지한다. 세션 키·접근 권한을 분리하고 안전한 연결을 사용한다. 세션 조회 부하나 장애 영향 분리가 필요하면 Redis를 분리한다.
- 계정당 활성 세션은 하나다. 새 로그인 성공 시 기존 세션을 종료하고 사용자에게 안내한다. 로그아웃·세션 교체 시 Refresh Token을 폐기하고 Gateway에서 Access Token을 즉시 차단한다. Gateway가 세션 상태를 확인할 수 없으면 보호 요청에 503을 반환하며 장애만으로 세션을 삭제하지 않는다. 발표용 설정 계정만 절대 종료 시각 전까지 동시 접속을 허용하며, 공유 세대 포인터로 전체 세션 종료를 유지한다(#109).
- Refresh Token Rotation과 재사용 탐지를 적용한다. 활성 세션에서 재사용이 감지되면 해당 세션을 종료한다. 이미 종료된 이전 세션의 토큰은 거부하되 현재 세션은 유지한다. 정상 동시 갱신은 BFF가 조율하며 응답 유실은 같은 작업 키로 60초 동안 재시도하는 계약을 따른다.
- 로그인 IP 제한 완화 초기안은 [현재 로그인 정책](api.md#로그인-ip-전달)으로 대체한다. 계정별로 15분 내 인증 10회 실패 시 15분 동안 추가 시도를 제한하고, 성공 시 실패 횟수를 초기화하며 존재하지 않는 아이디에도 동일한 제한과 응답을 적용하는 초기안은 유지한다. 계정별 제한은 아직 구현되지 않은 후속 목표이며 이번 변경에 포함하지 않는다.

후속 작업은 Gateway의 공개 경로·JWT·세션 검사, BFF 세션·IP 전달, Auth Service의 로그인 제한·갱신·Rotation, Eureka 배포 연동, 저장소 장애 및 동시성 검증이다. JWKS 캐시·장애 정책, 계정 제한의 경합 처리, Redis 고가용성, 구체적인 네트워크 주소와 BFF 세션 정리 방식은 구현 전에 확정한다.

## 세션 식별과 상태 확인

**상태: Auth 세션 생성·확인·로그아웃 구현, Gateway·BFF 연동과 갱신은 후속 작업**

배경과 대안은 [세션 식별 ADR](adr/0003-session-identification-and-state-check.md)을 따른다.

### 역할 분담

| 구성요소 | 책임 |
| --- | --- |
| Auth Service | 로그인 자격 증명·계정 상태 확인, 토큰·Auth 세션 ID 발급, 세션 상태 관리, 갱신·로그아웃 토큰 및 내부 호출자 검증 |
| Next.js BFF | 별도 BFF 세션 ID 쿠키 발급, Redis 토큰 보관·조회, Gateway에 Access JWT 전달 |
| Gateway | JWT 검증 → Auth에 세션 확인 → 대상 서비스에 검증된 사용자 ID 전달 |
| 대상 서비스 | 리소스 소유권·업무 권한 검사 |

### 두 세션 ID의 차이

| 구분 | 발급자 | 용도 |
| --- | --- | --- |
| Auth 세션 ID = JWT의 sid | Auth, 로그인마다 새 값 발급 | 로그인 세션의 활성·종료 상태 식별 |
| BFF 세션 ID | BFF | 브라우저 쿠키로 받아 Redis의 토큰 조회 |

**브라우저 쿠키에는 BFF 세션 ID만 제공한다.** Auth 세션 ID와 토큰을 브라우저의 인증 쿠키로 사용하지 않는다.

### 로그인과 보호 요청 흐름

로그인 시 Auth → Gateway → BFF로 토큰·Auth 세션 ID를 전달한다. BFF는 별도 BFF 세션 ID를 생성하고 이 ID에 Access Token·Refresh Token·Auth 세션 ID·만료 정보를 연결해 Redis에 저장한다. Auth가 BFF에 반환할 필드는 [로그인·갱신·로그아웃 계약](api.md#로그인갱신로그아웃의-목표-계약)을 따른다. BFF는 이 응답을 그대로 브라우저에 반환하지 않는다.

1. 브라우저 → BFF: BFF 세션 쿠키로 요청한다.
2. BFF → Gateway: Redis에서 조회한 Access JWT를 전달한다.
3. Gateway → Auth: JWT 검증 후 sub·sid로 세션 상태를 확인한다.
4. Auth: 계정·세션 일치, 현재 활성 여부, 절대 만료를 확인한다.
5. Gateway → 대상 서비스: 통과한 요청만 전달한다.

### 상태 확인과 저장 원칙

| 항목 | 원칙 |
| --- | --- |
| 확인 방식 | Gateway가 Auth 내부 API 호출. Redis 직접 조회하지 않음 |
| 최신 상태 | 활성 판정 캐시 없음, Auth가 Redis primary 조회 |
| 즉시 차단 | 종료 반영 후 확인하는 요청부터 거부. 이미 통과한 실행 중 요청은 취소하지 않음 |
| 확인 장애·시간 초과 | 보호 요청 503, BFF 세션·토큰 보존 |
| Redis | 같은 인스턴스 사용, Auth·BFF 키·접근 권한 분리, 안전한 연결 |
| 저장 책임 | Auth: 세션 상태 원본 / BFF: 브라우저 세션·토큰 보관 정보 |

**선택 이유:** 두 세션 ID를 분리해 브라우저 토큰 조회와 Auth 상태 관리를 구분한다. Auth 내부 API로 판정 규칙을 모으고, 상태가 있는 Redis에서 동시성을 제어해 저장소 간 추가 조정을 줄인다. Redis 인스턴스 분리는 현재 필수 조건이 아니다. 확정된 상세 내용은 [세션 확인 API 계약](api.md#세션-상태-확인-api), 남은 항목은 [미정 계약](api.md#세션-연동에서-추가로-확정할-계약)을 따른다.

## 구조 결정에 필요한 입력

- Access JWT의 `sub`는 `account.uuid`다. Gateway가 검증한 사용자 ID의 전달 필드와 대상 서비스의 신뢰 조건은 연동 설계에서 정한다.
- 외부 요청은 Gateway를 거치며 내부 서비스는 Gateway 우회 접근을 차단한다. 서비스 간 직접 호출 허용 여부와 신뢰 기준은 배포 설계에서 확정한다.
- 추가 어댑터의 세부 배치는 구현 범위에 맞춰 정한다.
- 외부 연동이 필요한 경우에는 응답 지연·장애·재시도 시 서비스가 어떻게 동작할지 정하고, 영향을 받는 계약에 반영한다.

동작은 [요구사항](requirements.md), 인증 검증과 키 운영은 [보안](security.md), 상태 저장은 [데이터베이스](database.md)를 참고한다.

## Member 연동 구현 (#40)

가입 애플리케이션의 `MemberProfileSetupService`가 저장 포트와 Member 생성 포트를 조율한다. `signup/adapter/out/http`의 어댑터는 Gateway에 전용 키를 전달하며 닉네임 조회 포트도 구현한다. MySQL 상태·잠금 구현은 공유 계정 출력 어댑터에 둔다. 스케줄러는 `signup/adapter/in/scheduling`에서 재시도 입력 포트를 호출한다. 새 외부 라이브러리는 추가하지 않는다.

가입 세 테이블의 커밋과 Member 생성은 분리한다. 재시도 상태는 MySQL에 영속화하고 같은 UUID의 Member 멱등 생성으로 응답 유실을 복구한다. 계정별 HTTP 시도를 잠금으로 직렬화하는 이유와 비용은 [ADR 0004](adr/0004-member-profile-setup.md)를 따른다. User Service 연동 방식에 관한 이전 미정 항목 중 가입 프로필 생성은 이 계약으로 확정했으며 탈퇴·세션 후속 작업은 포함하지 않는다.

## 세션 구현 경계 (#56)

세션은 로그인 수명주기에 속하므로 `login` 패키지에 배치한다. `LoginService`는 서명·자격 증명 재확인·세션 생성 순서를 조율하고, `LoginFinalization`이 MySQL 커밋 후 `SessionStorePort`로 세션을 저장한다. `SessionService`는 내부 상태 조회와 Refresh Token 해시 기반 종료 입력 포트를 구현한다. Redis 자료구조·Lua·만료는 `RedisSessionStoreAdapter`가 소유한다.

BFF 세션 ID와 Auth 세션 ID는 합치지 않는다. Gateway·BFF 저장소는 수정하지 않으며, Auth 내부 키 주입·상태 확인·로그아웃 라우팅·성공 후 BFF 정리는 후속 연동 조건이다. 갱신·Rotation은 이번 범위에 포함하지 않는다.

## 아이디 찾기 구성 (#60)

`recovery`는 아이디 찾기 웹 입력, 유스케이스, 계정 조회·메일 발송·요청 제한 출력 포트와 Brevo·Redis 어댑터를 소유한다. 기존 계정 테이블 조회 구현은 `account.adapter.out.mysql`에 두고 `LoginIdRecoveryConfig`에서 조립한다. 가입용 이메일 증명·코드·상태는 공유하지 않는다. Brevo 연결과 발신자·비밀값 설정, 이메일 정규화와 JSON 입력 검사는 기존 방식을 재사용한다. 스키마·의존성·비동기 실행 인프라는 추가하지 않는다.

## 비밀번호 재설정 구성 (#62)

recovery가 아이디·가입 이메일 확인, 인증번호 발송·검증과 재설정 권한의 수명을 관리한다. 공유 PasswordPolicy는 account/domain에 두고 기존 가입 검증 메서드는 같은 정책으로 위임한다. 가입 동작과 공개 메서드는 보존한다. MysqlPasswordResetCommitAdapter가 잠금·상태 재확인·세션 종료·비밀번호 커밋을 담당한다. 세션 자료구조는 login의 SessionStorePort가 소유하며 단일 활성 세션 포인터를 종료한다. 이전에 대체된 세션은 이미 비활성 상태이고 만료·이력을 유지한다.

## 회원탈퇴 연동 범위 (#64)

Auth의 withdrawal 유스케이스는 Bearer JWT와 Redis 세션으로 본인을 확인하고 account 저장 어댑터에서 로그인과 같은 account → login_credential 잠금을 사용한다. 웹 컨트롤러는 입력 포트만 호출한다. 애플리케이션은 신원 검증·저장·Member 정리 출력 포트를 사용하며, MySQL은 기존 account 패키지 어댑터에서 담당한다. Member DELETE는 기존 GatewayMemberProfileAdapter의 URL·서비스 인증·타임아웃 구성을 재사용한다.

Auth DB 익명화와 withdrawal_cleanup_pending = 1을 한 트랜잭션에 기록한다. Member 호출은 Auth 커밋 이후 스케줄러에서 수행한다. 완료 204 후 별도 계정 잠금 트랜잭션으로 pending = 0을 기록한다. 여러 인스턴스가 같은 항목을 호출할 수 있으므로 Member는 UUID 단위 멱등성과 영구 tombstone을 보장해야 한다. Auth 프로필 생성 재시도도 같은 계정 잠금을 사용하고, 탈퇴 후에는 Member 생성 요청을 보내지 않는다. 네트워크에서 늦게 도착한 생성 요청은 Member tombstone으로 차단한다.

| 구성요소 | 이번 구현과 후속 작업 |
| --- | --- |
| Auth #64 | JWT·활성 세션·비밀번호 확인, 원자적 익명화·세션 종료·대기 상태 저장, Member 204 확인까지 영속 재시도 |
| Member #27 | 제안 DELETE 구현, 내부 서비스 인증, 프로필 비노출·개인정보·양방향 관계 정리, tombstone·동시 생성/수정 차단, 멱등 204 확정 |
| Gateway | 탈퇴 경로를 보호 경로로 유지하고 Bearer JWT를 Auth에 전달, 모든 보호 요청에서 Auth 세션 확인, Member 내부 DELETE 라우팅·외부 우회 차단 |
| BFF | 서버에 저장된 Access JWT와 현재 비밀번호 전달, Auth 성공 시 BFF 세션·토큰·쿠키 정리, 응답 유실·이미 종료된 세션 처리 |

실제 Gateway·BFF·Member 파일은 이번 Auth 변경에 포함하지 않는다. Auth의 Redis 세션 검사로 기존 JWT의 비활성을 검증할 수 있으나 Gateway가 실제 보호 요청을 거부하는지는 후속 통합 검증이 필요하다. Member DELETE 미구현·인증/라우팅 장애 중에는 Auth 탈퇴를 유지하고 DB 대기 플래그와 경고로 미완료를 추적한다. Auth 200 시점의 Member 비노출은 아직 보장하지 않는다.

## 본인 계정 조회 구성 (#82)

Access JWT 검증은 토큰 발급과 같은 login이 소유한다. 출력 포트 `login/application/port/out/AccessTokenVerifier`와 구현 `login/adapter/out/crypto/RsaJwtVerifier`를 탈퇴와 본인 계정 조회가 함께 사용한다. 본인 계정 조회는 여러 기능이 공유하는 계정 책임이므로 `account/application`에 유스케이스를 두고, 웹 어댑터는 `account/adapter/in/web`, MySQL 조회는 기존 `account/adapter/out/mysql`에 둔다.

## BFF 세션 보관 (#92)

`login/adapter/in/web/BffSessionController`가 입력·응답을 담당하고 `application/port/in/BffSessionUseCase`를 호출한다. `application/service/BffSessionService`가 기존 AccessTokenVerifier·SessionStorePort로 JWT와 Auth 세션 상태를 확인한 뒤 `BffSessionStorePort`로 보관을 조율한다. `adapter/out/redis/RedisBffSessionStoreAdapter`는 JSON·해시 키·Redis 절대 만료·원자적 생성·삭제를 담당한다. DTO가 아닌 보관 모델은 `login/domain/BffSession`에 둔다.

`BffSessionConfig`는 기존 Redis 클라이언트와 검증기를 조립하며 새 Redis 연결 설정이나 시작 시 외부 조회를 만들지 않는다. 기존 Auth 세션의 발급·폐기 책임을 BFF 보관 서비스로 옮기지 않는다. Next.js와 Gateway 소비자 전환은 별도 저장소 작업이다. [ADR 0005](adr/0005-bff-session-http-storage.md)에 배경·대안·경계를 기록한다.
