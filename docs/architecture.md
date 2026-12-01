# 인증 서비스 아키텍처

상태 — 검토 초안. 기본 애플리케이션 진입점은 `com.kjh.auth.AuthApplication`이다. 이메일 인증 실행에는 Redis와 Brevo 설정이 필요하다. MySQL 연결 설정은 유지하며 Flyway 자동 실행은 현재 비활성화한다.

## 확정된 구성

- MSA에서 Auth Service와 User Service를 별도로 둔다. Auth Service의 내부 구조에는 헥사고날 아키텍처를 적용한다. 패키지 배치는 아래 헥사고날 패키지 구조를 따른다.
- MySQL 영속성 구현과 이후 개발에는 Spring Data JPA를 사용한다. 엔티티와 Repository는 `adapter/out/mysql` 안에 두고 기존 애플리케이션 포트를 통해 접근하며, 도메인과 포트에 JPA 타입을 노출하지 않는다. 테스트 데이터 준비·정리와 DB 결과 검증에는 JDBC를 사용할 수 있다. 결정 배경은 [JPA 전환 ADR](adr/0002-use-jpa-for-mysql.md)을 따른다.
- Auth Service는 로그인 정보를 관리한다. svc_identity의 user_profile은 닉네임과 사용자 유형을 관리하며, User Service가 관리하는 자체 프로필과 별개다.
- 웹 클라이언트는 로그인에 성공하면 Auth Service에서 JWT를 받는다. 보호 요청의 JWT는 API Gateway가 검증하고 사용자 ID를 추출해 대상 서비스에 전달한다. 대상 서비스는 전달받은 ID로 요청 주체를 식별하고 리소스 접근 권한을 판단한다.

## 헥사고날 패키지 구조

아래 구조는 신규 Java 파일 생성과 기존 파일 이동 시 따르는 배치 기준이다. 클래스명은 역할을 보여 주는 예시다. 필요한 패키지만 만들고, 테스트는 검증 대상의 운영 패키지에 맞춰 배치한다. 다른 배치가 필요하면 이유와 영향, 대상 경로를 제시해 승인받은 뒤 이 기준을 갱신한다.

```text
com.kjh.auth
├── AuthApplication
├── adapter
│   ├── in.web                 HTTP 요청 처리
│   │   ├── controller         인증 API 컨트롤러
│   │   ├── mapper             가입·로그인 요청 변환
│   │   ├── vo                 HTTP 요청·응답 VO와 필드 오류
│   │   └── exception          웹 예외와 전역 예외 처리
│   └── out
│       ├── mysql              저장·조회 어댑터
│       │   ├── entity         JPA 엔티티
│       │   └── repository     Spring Data 저장소와 조회 프로젝션
│       ├── redis
│       ├── email
│       └── crypto
├── application
│   ├── port.in
│   │   ├── command            가입, 이메일 인증, 로그인·토큰 발급
│   │   ├── query              아이디·닉네임 조회, 공개 키 조회
│   │   └── dto                유스케이스 입력·결과
│   ├── port.out
│   ├── service
│   │   ├── command
│   │   └── query
│   └── exception
├── domain
│   ├── model
│   └── exception
└── config                     Spring 빈 구성
```

- HTTP 요청·응답은 `adapter/in/web/vo`에서 `*RequestVo`와 `*ResponseVo`로 정의한다. MVC 인자 리졸버는 JSON 본문 크기(16 KiB)와 필드 타입을 검증한다. 로그인과 이메일 인증번호 검증의 요청 횟수는 본문을 파싱하기 전에 집계한다.
- `adapter/in/web/controller`의 컨트롤러가 입력 포트를 호출하고, `mapper`가 VO와 유스케이스 DTO를 변환한다. 웹 예외와 HTTP 오류 매핑은 `exception`에 둔다.
- MySQL 어댑터의 JPA 엔티티는 `entity`, 리포지토리와 조회 프로젝션은 `repository`에 둔다. 출력 포트 계약에 쓰는 타입은 애플리케이션이 소유한다.
- `application/port/in`과 `application/service`는 상태를 변경하는 `command`와 조회용 `query`로 나눈다. 도메인 불변식 위반은 `domain/exception`, 유스케이스 전제조건·처리 실패는 `application/exception`에서 정의한다.
- 여러 계층의 Bean 조립은 최상위 `config`에 둔다. Redis 클라이언트·JWT 서명처럼 단일 어댑터 전용 설정은 해당 어댑터의 `config`에 둔다.

이 트리는 채택한 배치 기준이다. 어댑터 전용 설정의 이동은 후속 소스 변경에서 적용한다.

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

- `CaregiverSignupService`는 Redis에서 가입 증명 처리권을 확보한 뒤 `Account`를 생성한다. 새 계정은 `ACTIVE`, `CAREGIVER`, 약관 동의 상태로 시작한다. 서비스는 저장 포트에 계정과 저장에 필요한 값, 비밀번호 해시를 전달한다.
- `CaregiverAccountStoreAdapter`는 JPA Repository로 `account`, `login_credential`, `user_profile`을 저장하며, `TransactionTemplate`과 `REQUIRES_NEW`로 하나의 독립된 MySQL 트랜잭션을 처리한다. `JpaTransactionManager`의 커밋까지 마친 뒤 저장 포트가 정상 반환하며, 실행·커밋 실패는 어댑터에서 기존 오류로 변환한다.
- 해싱·저장 실패 시 처리권을 해제한다. Redis 증명값은 MySQL 커밋 후 소비한다. 재시도와 소비 장애는 [보호자 가입 트랜잭션](database.md#보호자-가입-트랜잭션-auth-005)을 따른다.

이 경계는 현재 보호자 가입 구현을 설명한다. 다른 유스케이스의 트랜잭션 실행 위치와 전파 방식은 해당 작업의 원자성 요구에 따라 검토한다.

## 서비스 경계 제안

| 책임 | 제안 |
| --- | --- |
| 인증 수단 확인 | 인증 서비스가 자격 증명 검증과 인증 결과를 담당한다. |
| 세션 또는 토큰 수명 | 인증 서비스가 발급, 갱신, 폐기 결과를 관리한다. Gateway에서 요청의 JWT를 검증한다. Refresh Token Rotation과 기존 토큰을 즉시 무효화할지는 팀 논의 후 정한다. Gateway의 폐기 확인 방식도 이 결정에 따른다. |
| 리소스 접근 | 각 리소스 서비스가 해당 서비스의 소유권과 업무 권한을 검사한다. 공통 권한의 원본과 전달 방식은 호출자와 함께 결정한다. |
| 상태 변경 | 갱신·종료가 같은 세션에서 경합할 때의 우선순위와 원자적 변경을 보장할 저장 경계를 저장 구조 설계 시 합의한다. |

## 구조 결정에 필요한 입력

- Gateway가 추출할 JWT 클레임과 값의 의미를 정한다. 로그인 아이디를 사용할지, Auth Service와 User Service가 공유하는 내부 사용자 ID를 사용할지는 팀 논의 후 확정한다.
- 각 서비스가 Gateway 경유 요청만 받을지, 서비스 간 직접 호출도 허용할지는 팀 논의 후 확정한다. 허용한 호출 경로의 신뢰 기준은 [보안 정책](security.md)에서 정한다. 배포 단위도 함께 확인한다.
- 추가 어댑터의 세부 배치는 구현 범위에 맞춰 정한다.
- 외부 연동이 필요한 경우에는 응답 지연·장애·재시도 시 서비스가 어떻게 동작할지 정하고, 영향을 받는 계약에 반영한다.

동작은 [요구사항](requirements.md), 인증 검증과 키 운영은 [보안](security.md), 상태 저장은 [데이터베이스](database.md)를 참고한다.
