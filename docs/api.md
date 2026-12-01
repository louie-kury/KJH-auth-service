# 인증 서비스 API 계약 초안

로그인(AUTH-001), 보호자 회원가입(AUTH-005), 아이디 중복 확인(AUTH-012), 닉네임 중복 확인(AUTH-014), 보호자 가입 이메일 인증(AUTH-006)의 HTTP 계약은 아래 상세 절을 따른다. 나머지 항목은 호출자가 기대할 동작을 합의하기 위한 초안이다. 기능 범위와 수용 기준은 [요구사항](requirements.md), 자격 증명과 세션의 처리 기준은 [보안](security.md)을 따른다.

| 후보 작업 | 성공 시 호출자가 확인할 결과 | 계약에서 정할 실패 조건 |
| --- | --- | --- |
| [로그인 (AUTH-001)](#로그인-auth-001) | Next.js BFF가 Access JWT와 Refresh Token을 받는다. | 자격 증명 불일치, 신뢰 출처 확인 실패, 요청 제한, 일시적인 의존 서비스 장애 |
| 세션 갱신 (AUTH-003) | 유효한 Refresh Token으로 갱신하고 이전 토큰을 교체한다. | 만료, 폐기, 동시 갱신, 재사용 |
| 로그아웃 (AUTH-004) | 현재 세션을 로그아웃한다. 기존 토큰의 효력은 확정된 보안 정책에 따라 명시한다. | 이미 종료된 세션, 권한이 없는 세션, 처리 실패 |
| [보호자 회원가입 (AUTH-005)](#보호자-회원가입-auth-005) | 인증된 이메일과 필수 입력을 검증해 `svc_identity`에 저장하고 커밋 후 성공을 응답한다. | 이메일 인증 증명 오류, 입력 오류, 아이디·닉네임·이메일 중복, 의존성 장애 |
| [아이디 중복 확인 (AUTH-012)](#아이디-중복-확인-auth-012) | 아이디 사용 가능 여부를 확인한다. | 입력 오류, 지원하지 않는 콘텐츠 유형, MySQL 조회 실패 |
| [닉네임 중복 확인 (AUTH-014)](#닉네임-중복-확인-auth-014) | 닉네임 사용 가능 여부를 확인한다. | 입력 오류, 지원하지 않는 콘텐츠 유형, MySQL 조회 실패 |
| 이메일 인증번호 발송 (AUTH-006) | 가입 이메일로 인증번호를 발송한다. | 입력 오류, 이메일 중복, 발송 제한, 의존성 장애 |
| 이메일 인증번호 검증 (AUTH-006) | 입력한 인증번호를 검증하고 일회용 가입 증명값을 반환한다. | 이메일 중복, 불일치, 사용 불가, 검증 시도 제한, 의존성 장애 |

## 로그인 (AUTH-001)

`POST /api/v1/auth/login`

`AUTH_LOGIN_JWT_ENABLED=true`일 때 로그인과 JWKS 경로를 등록한다. 활성화하려면 `AUTH_LOGIN_TRUSTED_PEERS` 및 JWT 설정이 필요하다. [JWT 설정과 키 교체](security.md#로그인-jwt-설정과-키-교체)

Next.js BFF는 `application/json` 요청 본문에 문자열 `loginId`와 `password`를 전달한다. `loginId`는 ASCII 영문 대소문자와 숫자 4~20자이며 비교 시 대소문자를 구분하지 않는다. `password`의 짝이 없는 UTF-16 서로게이트는 `400 VALIDATION_FAILED`로 거부하며, 정상적인 보조 평면 문자를 허용하고 NFC 정규화 시 대소문자와 앞뒤 공백을 보존한다. 가입 비밀번호의 길이와 구성 규칙은 로그인에 적용하지 않는다. 요청 본문은 실제 읽은 바이트 기준 최대 16 KiB다.

성공 응답은 `200 OK`와 `Cache-Control: no-store`를 사용한다. `code`는 `200`이며 `data.accessToken`과 `data.refreshToken`에 문자열을 반환한다. 연동 시 Next.js BFF는 토큰을 서버에서 관리하고 브라우저에 세션 쿠키를 제공하며, 보호 요청에서는 Access JWT를 Gateway에 그대로 전달한다. Next.js와 Gateway 쪽 구현은 별도 작업이다. Refresh Token 갱신은 AUTH-003에서 제공한다.

실패 응답은 `code`, `errorCode`, `message`를 사용한다. 필드를 식별할 수 있는 400 오류는 `details`에 필드 이름과 메시지를 담는다. 401의 메시지는 `아이디 또는 비밀번호를 확인해 주세요.`다.

| HTTP 상태 | `errorCode` | 조건 |
| --- | --- | --- |
| `400` | `VALIDATION_FAILED` | 요청 필드 누락·타입·형식 오류, 잘못된 JSON 또는 JSON 객체가 아닌 본문 |
| `401` | `INVALID_CREDENTIALS` | 아이디 또는 비밀번호 불일치, 로그인 불가 계정, 저장 직전 자격 증명 재확인 실패 |
| `403` | `REQUEST_SOURCE_UNTRUSTED` | 신뢰 피어 또는 전달 IP 확인 실패 |
| `413` | `REQUEST_BODY_TOO_LARGE` | 본문이 16 KiB를 초과함 |
| `415` | `UNSUPPORTED_MEDIA_TYPE` | `Content-Type`이 누락되거나 `application/json`이 아님 |
| `429` | `RATE_LIMITED` | IP별 요청 한도 초과. `Retry-After`에 재시도까지 남은 초를 반환함 |
| `503` | `SERVICE_UNAVAILABLE` | MySQL·Redis 처리 또는 Access JWT 서명 실패 |

Refresh Token의 Redis 저장이 확인되지 않으면 503을 반환하고 토큰을 응답에 포함하지 않는다. 이때 먼저 커밋된 비밀번호 재해싱 결과는 유지한다. [로그인 저장 경계](database.md#로그인-저장-경계-auth-001)

### 로그인 IP 전달

- Next.js BFF는 외부 요청이 보낸 `X-Client-IP`를 제거하고 검증한 클라이언트 IP 리터럴 하나를 같은 이름의 헤더에 설정한다.
- Auth Service는 실제 소켓 피어가 배포 설정에서 허용한 IPv4·IPv6 주소 또는 CIDR에 속할 때 헤더를 사용한다. `/0` 범위는 허용하지 않는다. 신뢰 범위 밖의 피어, 누락·중복된 헤더 또는 유효한 IP 리터럴을 담지 않은 헤더는 403으로 응답한다.
- 피어와 전달 IP를 확인한 뒤 본문 파싱 전에 IP별 최근 10초 내 요청 3회 한도를 적용한다. 본문 입력이 잘못된 요청도 한도에 반영한다. 한도를 넘으면 429, Redis 처리에 실패하면 503을 반환한다.

### 공개 서명 키 조회

`GET /.well-known/jwks.json`

JWT 설정을 활성화하면 `200 OK` 응답 본문에 표준 JWKS 객체인 `{"keys":[...]}`를 반환한다. `keys`에는 공개 RSA 키만 포함한다. 각 키에는 `kid`가 있으며, Gateway는 JWT 헤더의 `kid`로 서명 검증 키를 선택한다. [JWT 설정과 키 교체](security.md#로그인-jwt-설정과-키-교체)

## 가입 API 공통 요청 본문 제한

보호자 회원가입, 아이디·닉네임 중복 확인, 이메일 인증번호 발송·검증의 요청 본문은 최대 16 KiB(16,384바이트)다. `Content-Length`가 없어도 서버는 JSON을 파싱하기 전에 실제로 읽은 바이트 수로 한도를 확인한다. 초과 시 `413 Content Too Large`를 반환한다. 오류 본문의 `errorCode`는 `REQUEST_BODY_TOO_LARGE`, `message`는 `요청 내용이 너무 깁니다. 내용을 줄여 다시 시도해 주세요.`이며 `details`는 생략한다.

## 보호자 회원가입 (AUTH-005)

`POST /api/v1/auth/signup/caregiver`

로그인 없이 호출할 수 있다. 애플리케이션 수준의 가입 호출 제한은 현재 적용하지 않는다.

### 요청

`Content-Type: application/json`인 JSON 객체에 아래 필드를 모두 전달한다. 아이디·닉네임 중복 확인 결과는 프런트엔드의 가입 흐름에 사용하며, 서버에는 이메일 인증 증명값을 제출한다.

| 필드 | 타입 | 입력 규칙 |
| --- | --- | --- |
| `loginId` | string | [아이디 중복 확인](#아이디-중복-확인-auth-012)과 같은 검증·비교 기준을 적용한다. |
| `name` | string | 앞뒤 공백을 제거한 뒤 코드 포인트 기준 2~50자다. 이름 중간의 공백은 거부한다. |
| `nickname` | string | [닉네임 중복 확인](#닉네임-중복-확인-auth-014)과 같은 검증·비교 기준을 적용한다. |
| `password` | string | Unicode NFC 정규화 후 코드 포인트 기준 15~64자다. 앞뒤 공백을 보존하며, 제어 문자가 포함되거나 공백만 있는 값은 거부한다. 아이디와 대소문자를 무시하고 비교했을 때 같으면 거부한다. |
| `phoneNumber` | string | `010`으로 시작하는 ASCII 숫자 11자리다. |
| `gender` | string | `MALE`, `FEMALE`, `UNKNOWN` 중 하나다. |
| `birthDate` | string | `YYYY-MM-DD` 형식의 실제 날짜다. MySQL `DATE` 범위에 맞춰 `1000-01-01`부터 `Asia/Seoul` 기준 오늘까지 허용한다. |
| `address` | string | 공백만으로 이뤄진 값을 거부하며 코드 포인트 기준 최대 255자다. 입력을 그대로 저장한다. |
| `termsAgreed` | boolean | `true`만 허용한다. |
| `email` | string | [이메일 인증](#보호자-가입-이메일-인증-auth-006)과 같은 정규화와 비교 기준을 적용한다. |
| `emailVerificationProof` | string | 이메일 인증번호 검증 응답에서 받은 가입 증명값을 그대로 전달한다. |

### 응답

계정 상태 `ACTIVE`와 사용자 유형 `CAREGIVER`를 서버에서 설정한다. `svc_identity`의 `account`, `login_credential`, `user_profile`이 하나의 트랜잭션으로 커밋되면 `201 Created`를 반환한다. JSON 본문의 `code`는 `201`이며 `data`에는 커밋된 회원 정보가 담긴다.

| `data` 필드 | 타입 | 의미 |
| --- | --- | --- |
| `uuid` | string | `account.uuid`에 저장한 공개 계정 UUID |
| `loginId` | string | `login_credential.login_id`에 저장한 로그인 아이디 |
| `nickname` | string | `user_profile.nickname`에 저장한 닉네임 |

```json
{
  "code": 201,
  "data": {
    "uuid": "550e8400-e29b-41d4-a716-446655440000",
    "loginId": "CaregiverTest01",
    "nickname": "초코보호자01"
  }
}
```

| HTTP 상태 | `errorCode` | 조건 |
| --- | --- | --- |
| `400` | `VALIDATION_FAILED` | 필수 필드 누락·타입·형식 오류, 잘못된 JSON 또는 JSON 객체가 아닌 본문 |
| `400` | `EMAIL_VERIFICATION_PROOF_INVALID` | 가입 증명값 형식이 잘못됐거나, 증명이 없거나 이미 소비됐거나 만료됐거나, 보호자 가입 목적의 증명이 아님 |
| `400` | `EMAIL_VERIFICATION_EMAIL_MISMATCH` | 유효하고 만료되지 않은 보호자 가입 증명의 인증 이메일이 요청 이메일과 다름 |
| `409` | `LOGIN_ID_ALREADY_EXISTS` | 아이디가 이미 등록됨 |
| `409` | `NICKNAME_ALREADY_EXISTS` | 닉네임이 이미 등록됨 |
| `409` | `EMAIL_ALREADY_EXISTS` | 이메일이 이미 등록됨 |
| `413` | `REQUEST_BODY_TOO_LARGE` | 공통 요청 본문 한도 초과 |
| `415` | `UNSUPPORTED_MEDIA_TYPE` | `Content-Type`이 누락되거나 `application/json`이 아님 |
| `503` | `SERVICE_UNAVAILABLE` | 같은 가입 증명을 다른 요청이 처리 중이거나 Redis 또는 MySQL 처리 실패 |

오류 본문에는 숫자 `code`, 문자열 `errorCode`와 `message`를 포함한다. 필드 검증 오류에는 `details` 배열에 해당 필드의 `field`와 `message`를 담는다. 비밀번호가 아이디와 같아서 거부되면 `password` 필드의 메시지는 `비밀번호는 아이디와 달라야 합니다.`다. 잘못된 JSON 및 필드를 식별할 수 없는 오류와 증명·중복·의존성 오류에는 `details`를 생략한다.

`EMAIL_VERIFICATION_EMAIL_MISMATCH`의 메시지는 `가입 이메일이 인증한 이메일과 다릅니다. 인증한 이메일로 수정하거나 변경한 이메일로 다시 인증해 주세요.`다. 응답에는 증명에 저장된 이메일을 포함하지 않는다.

### 저장과 재시도

- Redis에서 가입 증명값의 목적·이메일·만료 조건을 확인한 뒤 비밀번호를 해싱하고 MySQL에 가입 데이터를 저장한다. 증명 검증 중 Redis 장애는 `503 SERVICE_UNAVAILABLE`로 거부한다. 이메일 불일치 시에는 증명값을 보존하므로, 유효기간 안에 인증한 이메일로 수정해 다시 요청할 수 있다. 이미 소비됐거나 만료된 증명은 다시 사용할 수 없다.
- 아이디·닉네임·이메일의 유일성은 MySQL 고유 제약으로 보장한다. 중복 오류나 가입 저장 실패 시 증명값과 기존 만료 시각을 유지한다. 아이디·닉네임 중복은 값을 수정한 뒤 같은 증명으로 재시도할 수 있으며, 기존·탈퇴 계정의 이메일 중복은 재시도해도 가입할 수 없다.
- MySQL 커밋 후 증명값을 소비하며 Redis 삭제 실패에도 가입 성공 응답을 유지한다. 같은 증명의 재요청은 유효한 증명과 처리권이 남아 있으면 `503 SERVICE_UNAVAILABLE`, 증명이 소비·삭제됐으면 `400 EMAIL_VERIFICATION_PROOF_INVALID`로 거부한다. `409 EMAIL_ALREADY_EXISTS`는 유효한 증명으로 처리권을 획득한 뒤 MySQL 저장에서 이메일 고유 제약과 충돌할 때 반환한다.
- 증명 확인과 처리권 획득을 Redis에서 원자적으로 수행한다. 같은 증명을 처리 중인 요청이 있으면 해싱·DB 저장 전에 `503 SERVICE_UNAVAILABLE`로 거부한다. 해싱·가입 저장 실패 시 처리권을 해제하므로 남은 유효기간 안에 다시 요청할 수 있다. 성공 시 증명과 처리권을 함께 삭제한다.
- 처리권의 수명은 획득 시점의 증명 잔여 TTL이며 원래 증명 TTL은 연장하지 않는다. 서버 종료, 처리권 획득 응답 유실, 실패 후 해제 장애로 처리권이 남으면 기존 TTL 동안 재시도가 `503`으로 거부될 수 있다. Redis 복구 후 이메일을 다시 인증한다. 성공 후 삭제 장애에도 처리권이 남아 재시도가 `503`으로 거부될 수 있으며, 가입 성공은 유지된다.
- `svc_identity`에는 [Flyway 운영 기준](database.md#flyway-운영)에 따라 V1, V2를 순서대로 적용하고 Redis 연결을 구성한다.

## 아이디 중복 확인 (AUTH-012)

`POST /api/v1/auth/signup/login-id/check`

로그인 없이 호출할 수 있다. 현재 애플리케이션 수준의 호출 제한은 적용하지 않으며 적용 기준과 한도는 미결정이다.

### 요청

`Content-Type: application/json`인 JSON 객체에 `loginId`를 문자열로 전달한다. 영문 대소문자와 숫자만 4~20자 허용한다. 앞뒤 공백을 포함한 모든 공백은 입력 오류다.

```json
{"loginId":"petcare"}
```

### 응답

`200 OK` 응답의 `data.available`은 아이디가 사용 가능하면 `true`, 이미 등록되어 있으면 `false`다. MySQL의 아이디 고유 제약과 같은 비교 기준을 사용하므로 `PetCare`가 등록되어 있으면 `petcare`와 `PETCARE`도 `false`다. 조회 이후의 동시 가입은 최종 저장 시 고유 제약으로 처리한다.

```json
{"code":200,"data":{"available":false}}
```

| HTTP 상태 | `errorCode` | 조건 |
| --- | --- | --- |
| `400` | `VALIDATION_FAILED` | `loginId` 누락·타입·형식 오류, 잘못된 JSON 또는 JSON 객체가 아닌 본문 |
| `413` | `REQUEST_BODY_TOO_LARGE` | 공통 요청 본문 한도 초과 |
| `415` | `UNSUPPORTED_MEDIA_TYPE` | `Content-Type`이 누락되거나 `application/json`이 아님 |
| `503` | `SERVICE_UNAVAILABLE` | MySQL 조회 실패 |

오류 본문에는 숫자 `code`, 문자열 `errorCode`와 `message`를 포함한다. `loginId` 필드 오류에는 `details` 배열에 `field`가 `loginId`인 항목과 `message`를 포함한다. 잘못된 JSON, JSON 객체가 아닌 본문, `415`, `503`에서는 `details`를 생략한다.

### 실행 전제

`svc_identity`에 회원가입 테이블을 생성하는 Flyway V1 마이그레이션이 적용되어 있어야 한다. Flyway는 애플리케이션 기본 설정에서 비활성화되어 있다.

## 닉네임 중복 확인 (AUTH-014)

`POST /api/v1/auth/signup/nickname/check`

로그인 없이 호출할 수 있다. 애플리케이션 수준의 호출 제한 기준과 한도는 미결정이며 현재 호출 제한은 적용하지 않는다.

### 요청

`Content-Type: application/json`인 JSON 객체에 `nickname`을 문자열로 전달한다. 닉네임은 2~10자이며 완성된 한글 음절(`가`~`힣`), 영문 대소문자(`A`~`Z`, `a`~`z`), 숫자(`0`~`9`)만 허용한다. 입력받은 문자열 그대로 검증하며 공백 제거와 유니코드 정규화는 적용하지 않는다. 앞뒤나 중간의 공백, 분리된 한글 자모, 특수문자, 이모지가 포함된 입력은 거부한다.

```json
{"nickname":"momo"}
```

### 응답

`200 OK` 응답의 `data.available`은 닉네임이 사용 가능하면 `true`, 이미 등록돼 있으면 `false`다. 비교에는 MySQL의 닉네임 고유 제약과 같은 기준을 사용한다. 화면에 표시할 때는 입력한 영문 대소문자를 유지하고 중복 비교 시에는 영문 대소문자를 구분하지 않는다. `Momo`가 등록돼 있으면 `momo`도 `false`다. 조회 이후의 동시 가입은 최종 저장 시 고유 제약으로 처리한다.

```json
{"code":200,"data":{"available":false}}
```

| HTTP 상태 | `errorCode` | 조건 |
| --- | --- | --- |
| `400` | `VALIDATION_FAILED` | `nickname` 누락·타입·형식 오류, 잘못된 JSON 또는 JSON 객체가 아닌 본문 |
| `413` | `REQUEST_BODY_TOO_LARGE` | 공통 요청 본문 한도 초과 |
| `415` | `UNSUPPORTED_MEDIA_TYPE` | `Content-Type`이 누락되거나 `application/json`이 아님 |
| `503` | `SERVICE_UNAVAILABLE` | MySQL 조회 실패 |

오류 본문에는 숫자 `code`, 문자열 `errorCode`와 `message`를 포함한다. `nickname` 필드 오류에는 `details` 배열에 `field`가 `nickname`인 항목과 `message`를 포함한다. 잘못된 JSON, JSON 객체가 아닌 본문, `415`, `503`에서는 `details`를 생략한다.

### 실행 전제

`svc_identity`에 회원가입 테이블을 생성하는 Flyway V1 마이그레이션이 적용되어 있어야 한다. Flyway는 애플리케이션 기본 설정에서 비활성화되어 있다.

## 보호자 가입 이메일 인증 (AUTH-006)

요청 본문은 `application/json`이다. 로그인 없이 호출할 수 있다. 직접 접속에서는 실제 연결 IP를 사용하며, Gateway 경유 요청의 IP 처리 기준은 [Gateway 내부 인터페이스](#gateway-내부-인터페이스)를 따른다.

### 공통 응답 형식

두 API는 아래 공통 응답 계약을 따른다.

- 성공 본문은 숫자 `code`와 `data`를 포함한다. 반환 데이터가 없으면 `data`는 `null`이다.
- 실패 본문은 숫자 `code`, 고정 문자열 `errorCode`, 사람이 읽을 수 있는 `message`를 포함한다.
- 본문의 `code`는 실제 HTTP 상태와 일치한다. 프런트엔드의 오류 분기는 `errorCode`를 사용한다.
- 필드별 유효성 오류는 `VALIDATION_FAILED`로 반환하고 오류가 한 개여도 `details` 배열에 `field`와 `message`를 포함한다. 식별 가능한 모든 필드 오류를 수집한다.
- 비즈니스 오류와 필드를 식별할 수 없는 잘못된 JSON에는 `details`를 생략한다.
- 두 API에서 기존·탈퇴 계정의 이메일은 `409 EMAIL_ALREADY_EXISTS`로 거부한다. `message`는 `이미 사용 중인 이메일입니다. 다른 이메일을 입력해 주세요.`이며 `details`는 생략한다.
- `rejectedValue`는 기본 생략한다. 비밀번호·인증번호·가입 증명값 등 민감한 입력은 포함하지 않는다. 내부 예외나 DB 오류를 응답에 노출하지 않는다.

### 이메일 인증번호 발송

`POST /api/v1/auth/signup/email/code`

입력한 이메일로 보호자 가입용 인증번호를 발송한다.

#### 요청

| 필드 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| `email` | string | O | 인증번호를 받을 이메일 |

```http
POST /api/v1/auth/signup/email/code HTTP/1.1
Content-Type: application/json

{
  "email": "user@example.com"
}
```

#### 성공 응답

```http
HTTP/1.1 202 Accepted
Content-Type: application/json

{
  "code": 202,
  "data": null
}
```

`202`는 Brevo 발송 접수와 Redis 코드 활성화를 뜻한다. 실제 수신은 Brevo 배달 이벤트로 확인한다.

#### 실패 응답

| HTTP 상태 | 오류 코드 | 조건 |
| --- | --- | --- |
| `400` | `VALIDATION_FAILED` | 이메일 누락·타입·형식 오류, 잘못된 JSON |
| `403` | `REQUEST_SOURCE_UNTRUSTED` | 유효한 요청 출처 IP를 확인할 수 없음 |
| `413` | `REQUEST_BODY_TOO_LARGE` | 공통 요청 본문 한도 초과 |
| `409` | `EMAIL_ALREADY_EXISTS` | 기존·탈퇴 계정에 등록된 이메일 |
| `429` | `EMAIL_RESEND_COOLDOWN` | 같은 이메일의 발송 예약·재발송 간격 60초 제한 |
| `429` | `EMAIL_SEND_LIMIT_EXCEEDED` | 같은 이메일로 최근 1시간 발송 5회 도달 |
| `429` | `RATE_LIMITED` | IP·서비스 전체 발송 한도 초과 |
| `503` | `SERVICE_UNAVAILABLE` | MySQL 이메일 조회, Brevo HTTP API 또는 Redis 처리 실패 |

```http
HTTP/1.1 400 Bad Request
Content-Type: application/json

{
  "code": 400,
  "errorCode": "VALIDATION_FAILED",
  "message": "입력한 정보를 다시 확인해 주세요.",
  "details": [
    {
      "field": "email",
      "message": "이메일 형식이 올바르지 않습니다."
    }
  ]
}
```

```http
HTTP/1.1 429 Too Many Requests
Content-Type: application/json
Retry-After: 60

{
  "code": 429,
  "errorCode": "EMAIL_RESEND_COOLDOWN",
  "message": "인증번호는 60초 간격으로 요청할 수 있습니다."
}
```

이메일별 시간당 한도에 도달하면 `errorCode`는 `EMAIL_SEND_LIMIT_EXCEEDED`, `message`는 `이메일별 인증번호 발송은 최근 1시간에 최대 5회까지 가능합니다.`다. 재발송 간격과 시간당 한도에 동시에 걸리면 시간당 한도를 안내한다.

`Retry-After`는 모든 제한을 고려해 재시도까지 기다릴 초다. 예시의 `60`은 고정값이 아니며 현재 제한 상태에 따라 달라진다.

#### 처리 규칙

- 이메일은 [공통 정규화 기준](security.md#보호자-가입용-이메일-인증)에 따라 앞뒤 공백을 제거하고 전체를 소문자로 변환한다. ASCII 주소를 사용하며 `+tag`와 점은 보존한다.
- 발송 예약 전에 계정 이메일을 조회한다. 이미 등록됐거나 조회에 실패하면 발송 예약과 메일 발송을 진행하지 않는다.
- 인증번호는 ASCII 숫자 6자리이며 발송 접수 후 5분간 유효하다.
- 새 인증번호 발송이 성공하면 이전 인증번호를 폐기한다. 발송 실패 시 아직 유효한 기존 코드는 유지한다.
- 발송 예약에 성공한 요청은 Brevo 발송 실패 시에도 한도에 반영한다. 제한 수치는 [보안 정책](security.md#보호자-가입용-이메일-인증)을 따른다.

### 이메일 인증번호 검증

`POST /api/v1/auth/signup/email/verify`

인증번호를 확인하고 보호자 가입에 사용할 일회용 증명값을 발급한다.

#### 요청

| 필드 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| `email` | string | O | 인증번호를 받은 이메일 |
| `code` | string | O | ASCII 숫자 6자리. 선행 0을 보존하도록 문자열로 전달 |

```http
POST /api/v1/auth/signup/email/verify HTTP/1.1
Content-Type: application/json

{
  "email": "user@example.com",
  "code": "012345"
}
```

#### 성공 응답

```http
HTTP/1.1 200 OK
Content-Type: application/json
Cache-Control: no-store

{
  "code": 200,
  "data": {
    "emailVerificationProof": "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFG"
  }
}
```

| 필드 | 타입 | 설명 |
| --- | --- | --- |
| `data.emailVerificationProof` | string | 인증 이메일과 보호자 가입 목적에 묶인 일회용 증명값. 유효기간 10분 |

증명값 예시는 설명용이다. 클라이언트는 실제 값을 해석하거나 변경하지 않고 후속 회원가입 요청에 그대로 전달한다.

#### 실패 응답

| HTTP 상태 | 오류 코드 | 조건 |
| --- | --- | --- |
| `400` | `VALIDATION_FAILED` | 필수 필드 누락·타입 오류, 잘못된 JSON, 인증번호 형식 오류 |
| `400` | `VERIFICATION_CODE_MISMATCH` | 활성 인증번호와 제출한 번호가 불일치 |
| `400` | `VERIFICATION_CODE_UNAVAILABLE` | 사용 가능한 코드 없음. 미발급·만료·이미 소비·실패 한도에 따른 무효화 포함 |
| `403` | `REQUEST_SOURCE_UNTRUSTED` | 유효한 요청 출처 IP를 확인할 수 없음 |
| `413` | `REQUEST_BODY_TOO_LARGE` | 공통 요청 본문 한도 초과 |
| `409` | `EMAIL_ALREADY_EXISTS` | 기존·탈퇴 계정에 등록된 이메일. 인증번호 발송 후 가입된 경우 포함 |
| `429` | `RATE_LIMITED` | IP별 검증 요청 또는 이메일별 검증 실패 한도 초과 |
| `503` | `SERVICE_UNAVAILABLE` | MySQL 이메일 조회 또는 Redis 처리 실패 |

```http
HTTP/1.1 400 Bad Request
Content-Type: application/json

{
  "code": 400,
  "errorCode": "VERIFICATION_CODE_MISMATCH",
  "message": "인증번호가 일치하지 않습니다. 확인 후 다시 입력해 주세요."
}
```

```http
HTTP/1.1 400 Bad Request
Content-Type: application/json

{
  "code": 400,
  "errorCode": "VERIFICATION_CODE_UNAVAILABLE",
  "message": "사용할 수 없는 인증번호입니다. 인증번호를 다시 요청해 주세요."
}
```

#### 처리 규칙

- 같은 코드의 동시 검증 요청에서는 한 요청만 성공한다.
- IP별 검증 요청 한도를 먼저 적용하고, 인증번호 검증·소비 전에 계정 이메일을 다시 조회한다. 이미 등록됐거나 조회에 실패하면 코드를 소비하거나 가입 증명값을 발급하지 않는다.
- 이메일 조회 이후의 동시 가입까지 원자적으로 차단하지는 않으며, 최종 가입의 DB 이메일 고유 제약으로 중복 가입을 거부한다.
- 코드별 다섯 번째 불일치 시 코드를 무효화한다. 코드 재발급으로 이메일별 누적 실패 한도는 초기화되지 않는다.
- 증명값 해시를 키로 이메일과 목적을 Redis에 TTL 10분으로 저장한다.
- 코드 소비 후 증명값 저장에 실패하면 재인증한다. 증명값 유실·만료 시에도 재인증한다.
- 증명값은 [보호자 회원가입](#보호자-회원가입-auth-005)에서 한 번만 소비할 수 있다.

### 가입 증명 폐기

`POST /api/v1/auth/signup/email/proof/revoke`

JSON 본문에 `emailVerificationProof` 문자열을 전달한다. 증명 보유 자체가 폐기 권한이며 이메일은 전달하지 않는다. 성공 응답은 `200 {"code":200,"data":null}`과 `Cache-Control: no-store`다. 이미 소비·만료·폐기됐거나 없는 증명도 같은 응답을 반환한다. 다른 목적의 값은 삭제하지 않는다. 인증번호와 요청 제한 카운터는 변경하지 않는다.

- 누락·비문자열·잘못된 JSON은 `400 VALIDATION_FAILED`, 증명 문자열 형식 오류는 `400 EMAIL_VERIFICATION_PROOF_INVALID`다.
- 기존 출처 검사와 본문 제한을 적용한다. 출처 오류는 `403 REQUEST_SOURCE_UNTRUSTED`, 본문 초과는 `413 REQUEST_BODY_TOO_LARGE`, 미지원 미디어 타입은 `415 UNSUPPORTED_MEDIA_TYPE`이다.
- Redis 장애나 결과를 확인할 수 없는 경우 `503 SERVICE_UNAVAILABLE`을 반환한다. 같은 증명으로 폐기를 재시도할 수 있다.
- 폐기 완료 후 증명을 확인하는 가입은 거부한다. 폐기 전에 이미 증명 확인을 통과한 가입은 완료될 수 있으며, 폐기는 생성된 계정을 취소하지 않는다.
- 화면은 홈 이동·가입 취소 시 폐기를 요청하고 보관한 증명을 제거한다. 다시 가입할 때 이메일 인증부터 진행한다. 가입 제출 중에는 가입 결과를 먼저 확인하도록 이동·취소를 제한한다. 폐기 요청이 도착하지 않거나 실패하면 서버 증명은 기존 만료시각까지 남을 수 있다.

### 공통 오류 예시와 미지원 미디어 타입

발송·검증에 공통으로 적용한다. 여러 조건이 실패하면 처리 순서에서 먼저 확인한 오류를 반환할 수 있다.

```http
HTTP/1.1 403 Forbidden
Content-Type: application/json

{
  "code": 403,
  "errorCode": "REQUEST_SOURCE_UNTRUSTED",
  "message": "요청을 확인할 수 없습니다. 잠시 후 다시 시도해 주세요."
}
```

```http
HTTP/1.1 503 Service Unavailable
Content-Type: application/json

{
  "code": 503,
  "errorCode": "SERVICE_UNAVAILABLE",
  "message": "일시적으로 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요."
}
```

JSON 이외의 요청은 `415 Unsupported Media Type`과 공통 오류 본문을 반환한다. `errorCode`는 `UNSUPPORTED_MEDIA_TYPE`, `message`는 `요청 형식이 올바르지 않습니다. 다시 시도해 주세요.`다. 검증 요청은 IP 제한 확인 후 미디어 타입과 본문을 검사한다.

### 문서 작성 참고

현재 계약은 이 Markdown 문서에 기록하며, 실행 중인 애플리케이션에서 Swagger UI와 기계 판독용 OpenAPI JSON을 제공한다. 두 기능은 기본 비활성화 상태이며 [활성화 방법과 조회 주소](../README.md#swagger-ui와-openapi)를 따른다. 생성 문서에는 `/api/v1/auth/**` API와 `/.well-known/jwks.json` 조회를 포함한다. 로그인과 JWKS 명세는 로그인 기능이 비활성화된 경우에도 문서에 표시되지만, 실제 경로는 `AUTH_LOGIN_JWT_ENABLED=true`와 로그인 실행 설정을 갖춘 경우에만 등록된다.

상태 코드별 응답·헤더·예시 구분은 OpenAPI와 Swagger 공식 가이드를 참고한다. [OpenAPI Responses Object](https://spec.openapis.org/oas/v3.1.2.html#responses-object) · [Swagger 응답 작성 가이드](https://swagger.io/docs/specification/v3_0/describing-responses/) · [Swagger 예시 작성 가이드](https://swagger.io/docs/specification/v3_0/adding-examples/)

## Gateway 내부 인터페이스

보호 요청(AUTH-002)의 내부 인터페이스는 [아키텍처](architecture.md)와 [보안 정책](security.md)에 정의된 경계를 따른다. 사용자 ID의 전달 필드와 값 형식은 인터페이스가 확정되면 이 문서에 명시한다.

AUTH-006의 Gateway는 클라이언트가 보낸 `X-Client-IP`를 제거하고 관측한 클라이언트 IP 리터럴 하나를 넣는다. Auth Service는 신뢰 대상으로 설정된 Gateway 피어에서 온 요청에 한해 이 값을 사용한다. 그 외 직접 요청은 실제 연결 IP를 사용하고 전달된 IP 헤더를 무시한다. Gateway가 설정되지 않아도 직접 요청할 수 있다. 신뢰된 Gateway 요청에서 헤더가 누락되거나 잘못되면 403으로 거부한다.

## 계약 확정에 필요한 결정

- 호출자 유형과 신뢰 경계를 정한 뒤 전송 방식, 버전, 요청·응답 형식과 인증 정보 전달 방식을 정의한다.
- 웹 API를 채택하면 경로와 HTTP 메서드, 상태 코드, 오류 본문을 작업별로 명시한다. 자격 증명 오류 응답에서 계정 존재 여부를 추론할 수 있는지도 검토한다.
- 재시도 가능한 실패와 중복 요청의 효과를 구분한다. 계약 변경 시 영향을 받는 호출자와 전환 절차를 기록한다.
