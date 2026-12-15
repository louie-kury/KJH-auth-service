# 인증 서비스 API 계약

이 문서는 구현된 HTTP API의 요청·응답과 호출자가 확인할 오류 및 재시도 조건을 설명한다. 공개 인터페이스를 변경하거나 호출자를 연동할 때 확인한다. 기능 범위와 수용 기준은 [요구사항](requirements.md), 자격 증명과 세션의 처리 기준은 [보안](security.md)을 따른다.

구현된 API는 가입부터 로그인까지의 흐름으로 배치했다. 가입 증명은 회원가입에 필요하지만, 이메일 인증과 아이디·닉네임 중복 확인의 표시 순서는 서버가 강제하지 않는다. 가입 증명 폐기는 선택적으로 호출한다.

## 가입 API 공통 요청 본문 제한

보호자 회원가입, 아이디·닉네임 중복 확인, 이메일 인증번호 발송·검증의 요청 본문은 최대 16 KiB(16,384바이트)다. `Content-Length`가 없어도 서버는 JSON을 파싱하기 전에 실제로 읽은 바이트 수로 한도를 확인한다. 초과 시 `413 Content Too Large`를 반환한다. 오류 본문의 `errorCode`는 `REQUEST_BODY_TOO_LARGE`, `message`는 `요청 내용이 너무 깁니다. 내용을 줄여 다시 시도해 주세요.`이며 `details`는 생략한다.

아이디 중복 확인에는 회원가입 테이블이 필요하고, 닉네임 중복 확인에는 Gateway·Member 연결이 필요하다. 데이터베이스 및 마이그레이션 준비는 [데이터베이스 운영 기준](database.md#스키마-적용)을 따른다.

## 보호자 가입 이메일 인증 (AUTH-006)

요청 본문은 `application/json`이다. 로그인 없이 호출할 수 있다. 발송·검증·증명 폐기는 직접 연결 IP와 `X-Client-IP`의 유무·형식·중복에 의존하지 않는다.

### 공통 응답 형식

두 API는 아래 공통 응답 계약을 따른다.

- 성공 본문은 숫자 `code`와 `data`를 포함한다. 반환 데이터가 없으면 `data`는 `null`이다.
- 실패 본문은 숫자 `code`, 고정 문자열 `errorCode`, 사람이 읽을 수 있는 `message`를 포함한다.
- 본문의 `code`는 실제 HTTP 상태와 일치한다. 프런트엔드의 오류 분기는 `errorCode`를 사용한다.
- 필드별 유효성 오류는 `VALIDATION_FAILED`로 반환하고 오류가 한 개여도 `details` 배열에 `field`와 `message`를 포함한다. 식별 가능한 모든 필드 오류를 수집한다.
- 비즈니스 오류와 필드를 식별할 수 없는 잘못된 JSON에는 `details`를 생략한다.
- 두 API에서 현재 account.email에 등록된 이메일은 `409 EMAIL_ALREADY_EXISTS`로 거부한다. `message`는 `이미 사용 중인 이메일입니다. 다른 이메일을 입력해 주세요.`이며 `details`는 생략한다.
- `rejectedValue`는 기본 생략한다. 비밀번호·인증번호·가입 증명값 등 민감한 입력은 포함하지 않는다. 내부 예외나 DB 오류를 응답에 노출하지 않는다.

### 이메일 인증번호 발송

`POST /api/auth/signup/email/code`

입력한 이메일로 보호자 가입용 인증번호를 발송한다.

#### 요청

| 필드    | 타입   | 필수 | 설명                   |
| ------- | ------ | ---- | ---------------------- |
| `email` | string | O    | 인증번호를 받을 이메일 |

```http
POST /api/auth/signup/email/code HTTP/1.1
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

| HTTP 상태 | 오류 코드                   | 조건                                                   |
| --------- | --------------------------- | ------------------------------------------------------ |
| `400`     | `VALIDATION_FAILED`         | 이메일 누락·타입·형식 오류, 잘못된 JSON                |
| `413`     | `REQUEST_BODY_TOO_LARGE`    | 공통 요청 본문 한도 초과                               |
| `409`     | `EMAIL_ALREADY_EXISTS`      | 현재 account.email에 등록된 이메일                         |
| `429`     | `EMAIL_RESEND_COOLDOWN`     | 같은 이메일의 발송 예약·재발송 간격 60초 제한          |
| `429`     | `EMAIL_SEND_LIMIT_EXCEEDED` | 같은 이메일로 최근 1시간 발송 5회 도달                 |
| `429`     | `RATE_LIMITED`              | 서비스 전체 발송 한도 초과                          |
| `503`     | `SERVICE_UNAVAILABLE`       | MySQL 이메일 조회, Brevo HTTP API 또는 Redis 처리 실패 |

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

`POST /api/auth/signup/email/verify`

인증번호를 확인하고 보호자 가입에 사용할 일회용 증명값을 발급한다.

#### 요청

| 필드    | 타입   | 필수 | 설명                                                |
| ------- | ------ | ---- | --------------------------------------------------- |
| `email` | string | O    | 인증번호를 받은 이메일                              |
| `code`  | string | O    | ASCII 숫자 6자리. 선행 0을 보존하도록 문자열로 전달 |

```http
POST /api/auth/signup/email/verify HTTP/1.1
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

| 필드                          | 타입   | 설명                                                               |
| ----------------------------- | ------ | ------------------------------------------------------------------ |
| `data.emailVerificationProof` | string | 인증 이메일과 보호자 가입 목적에 묶인 일회용 증명값. 유효기간 10분 |

증명값 예시는 설명용이다. 클라이언트는 실제 값을 해석하거나 변경하지 않고 후속 회원가입 요청에 그대로 전달한다.

#### 실패 응답

| HTTP 상태 | 오류 코드                       | 조건                                                                      |
| --------- | ------------------------------- | ------------------------------------------------------------------------- |
| `400`     | `VALIDATION_FAILED`             | 필수 필드 누락·타입 오류, 잘못된 JSON, 인증번호 형식 오류                 |
| `400`     | `VERIFICATION_CODE_MISMATCH`    | 활성 인증번호와 제출한 번호가 불일치                                      |
| `400`     | `VERIFICATION_CODE_UNAVAILABLE` | 사용 가능한 코드 없음. 미발급·만료·이미 소비·실패 한도에 따른 무효화 포함 |
| `413`     | `REQUEST_BODY_TOO_LARGE`        | 공통 요청 본문 한도 초과                                                  |
| `409`     | `EMAIL_ALREADY_EXISTS`          | 현재 account.email에 등록된 이메일. 인증번호 발송 후 가입된 경우 포함         |
| `429`     | `RATE_LIMITED`                  | 서비스 전체 검증 요청 또는 이메일별 검증 실패 한도 초과                          |
| `503`     | `SERVICE_UNAVAILABLE`           | MySQL 이메일 조회 또는 Redis 처리 실패                                    |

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
- 모든 검증 요청은 본문 검사·MySQL 조회·이메일별 Redis 키 생성 전에 서비스 전체의 최근 1분 요청 한도를 적용한다. 기본 600회이며 `AUTH_SIGNUP_EMAIL_GLOBAL_VERIFICATION_LIMIT_PER_MINUTE`의 양수로 조정한다. IP·이메일에 의존하지 않고 Auth 직접 호출에도 적용한다. 잘못된 본문도 포함하며, 초과 시 `429 RATE_LIMITED`와 `Retry-After`, Redis 장애·결과 부재 시 `503 SERVICE_UNAVAILABLE`을 반환한다. 한도 초과 시 본문·미디어 타입 오류보다 429를 먼저 반환할 수 있다.
- 인증번호 검증·소비 전에 계정 이메일을 다시 조회한다. 이미 등록됐거나 조회에 실패하면 코드를 소비하거나 가입 증명값을 발급하지 않는다.
- 이메일 조회 이후의 동시 가입까지 원자적으로 차단하지는 않으며, 최종 가입의 DB 이메일 고유 제약으로 중복 가입을 거부한다.
- 코드별 다섯 번째 불일치 시 코드를 무효화한다. 코드 재발급으로 이메일별 누적 실패 한도는 초기화되지 않는다.
- 증명값 해시를 키로 이메일과 목적을 Redis에 TTL 10분으로 저장한다.
- 코드 소비 후 증명값 저장에 실패하면 재인증한다. 증명값 유실·만료 시에도 재인증한다.
- 증명값은 [보호자 회원가입](#보호자-회원가입-auth-005)에서 한 번만 소비할 수 있다.

### 가입 증명 폐기

`POST /api/auth/signup/email/proof/revoke`

JSON 본문에 `emailVerificationProof` 문자열을 전달한다. 증명 보유 자체가 폐기 권한이며 이메일은 전달하지 않는다. 성공 응답은 `200 {"code":200,"data":null}`과 `Cache-Control: no-store`다. 이미 소비·만료·폐기됐거나 없는 증명도 같은 응답을 반환한다. 다른 목적의 값은 삭제하지 않는다. 인증번호와 요청 제한 카운터는 변경하지 않는다.

- 누락·비문자열·잘못된 JSON은 `400 VALIDATION_FAILED`, 증명 문자열 형식 오류는 `400 EMAIL_VERIFICATION_PROOF_INVALID`다.
- IP 출처 검사는 적용하지 않는다. 본문 초과는 `413 REQUEST_BODY_TOO_LARGE`, 미지원 미디어 타입은 `415 UNSUPPORTED_MEDIA_TYPE`이다.
- Redis 장애나 결과를 확인할 수 없는 경우 `503 SERVICE_UNAVAILABLE`을 반환한다. 같은 증명으로 폐기를 재시도할 수 있다.
- 폐기 완료 후 증명을 확인하는 가입은 거부한다. 폐기 전에 이미 증명 확인을 통과한 가입은 완료될 수 있으며, 폐기는 생성된 계정을 취소하지 않는다.
- 화면은 홈 이동·가입 취소 시 폐기를 요청하고 보관한 증명을 제거한다. 다시 가입할 때 이메일 인증부터 진행한다. 가입 제출 중에는 가입 결과를 먼저 확인하도록 이동·취소를 제한한다. 폐기 요청이 도착하지 않거나 실패하면 서버 증명은 기존 만료시각까지 남을 수 있다.

### 공통 오류 예시와 미지원 미디어 타입

발송·검증에 공통으로 적용한다. 여러 조건이 실패하면 처리 순서에서 먼저 확인한 오류를 반환할 수 있다.

```http
HTTP/1.1 503 Service Unavailable
Content-Type: application/json

{
  "code": 503,
  "errorCode": "SERVICE_UNAVAILABLE",
  "message": "일시적으로 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요."
}
```

JSON 이외의 요청은 `415 Unsupported Media Type`과 공통 오류 본문을 반환한다. `errorCode`는 `UNSUPPORTED_MEDIA_TYPE`, `message`는 `요청 형식이 올바르지 않습니다. 다시 시도해 주세요.`다. 발송·검증·증명 폐기는 미디어 타입과 본문 제한을 검사한다.

## 아이디 중복 확인 (AUTH-012)

`POST /api/auth/signup/login-id/check`

로그인 없이 호출할 수 있다. 현재 애플리케이션 수준의 호출 제한은 적용하지 않으며 적용 기준과 한도는 미결정이다.

### 요청

`Content-Type: application/json`인 JSON 객체에 `loginId`를 문자열로 전달한다. 영문 대소문자와 숫자만 4~20자 허용한다. 앞뒤 공백을 포함한 모든 공백은 입력 오류다.

```json
{ "loginId": "petcare" }
```

### 응답

`200 OK` 응답의 `data.available`은 아이디가 사용 가능하면 `true`, 이미 등록되어 있으면 `false`다. MySQL의 아이디 고유 제약과 같은 비교 기준을 사용하므로 `PetCare`가 등록되어 있으면 `petcare`와 `PETCARE`도 `false`다. 조회는 예약이 아니며 생성 시 Member의 유일 인덱스로 최종 판정한다.

```json
{ "code": 200, "data": { "available": false } }
```

| HTTP 상태 | `errorCode`              | 조건                                                                  |
| --------- | ------------------------ | --------------------------------------------------------------------- |
| `400`     | `VALIDATION_FAILED`      | `loginId` 누락·타입·형식 오류, 잘못된 JSON 또는 JSON 객체가 아닌 본문 |
| `413`     | `REQUEST_BODY_TOO_LARGE` | 공통 요청 본문 한도 초과                                              |
| `415`     | `UNSUPPORTED_MEDIA_TYPE` | `Content-Type`이 누락되거나 `application/json`이 아님                 |
| `503`     | `SERVICE_UNAVAILABLE`    | MySQL 조회 실패                                                       |

오류 본문에는 숫자 `code`, 문자열 `errorCode`와 `message`를 포함한다. `loginId` 필드 오류에는 `details` 배열에 `field`가 `loginId`인 항목과 `message`를 포함한다. 잘못된 JSON, JSON 객체가 아닌 본문, `415`, `503`에서는 `details`를 생략한다.

## 닉네임 중복 확인 (AUTH-014)

`POST /api/auth/signup/nickname/check`

로그인 없이 호출할 수 있다. 애플리케이션 수준의 호출 제한 기준과 한도는 미결정이며 현재 호출 제한은 적용하지 않는다.

### 요청

`Content-Type: application/json`인 JSON 객체에 `nickname`을 문자열로 전달한다. 닉네임은 2~10자이며 완성된 한글 음절(`가`~`힣`), 영문 대소문자(`A`~`Z`, `a`~`z`), 숫자(`0`~`9`)만 허용한다. 입력받은 문자열 그대로 검증하며 공백 제거와 유니코드 정규화는 적용하지 않는다. 앞뒤나 중간의 공백, 분리된 한글 자모, 특수문자, 이모지가 포함된 입력은 거부한다.

```json
{ "nickname": "momo" }
```

### 응답

`200 OK` 응답의 `data.available`은 닉네임이 사용 가능하면 `true`, 이미 등록돼 있으면 `false`다. Auth 전용 서비스 자격으로 Gateway를 경유해 Member에서 조회한다. Member의 MongoDB 유일 인덱스와 같은 기준을 사용한다. 화면에 표시할 때는 입력한 영문 대소문자를 유지하고 중복 비교 시에는 영문 대소문자를 구분하지 않는다. `Momo`가 등록돼 있으면 `momo`도 `false`다. 조회는 예약이 아니며 생성 시 Member의 유일 인덱스로 최종 판정한다.

```json
{ "code": 200, "data": { "available": false } }
```

| HTTP 상태 | `errorCode`              | 조건                                                                   |
| --------- | ------------------------ | ---------------------------------------------------------------------- |
| `400`     | `VALIDATION_FAILED`      | `nickname` 누락·타입·형식 오류, 잘못된 JSON 또는 JSON 객체가 아닌 본문 |
| `413`     | `REQUEST_BODY_TOO_LARGE` | 공통 요청 본문 한도 초과                                               |
| `415`     | `UNSUPPORTED_MEDIA_TYPE` | `Content-Type`이 누락되거나 `application/json`이 아님                  |
| `503`     | `SERVICE_UNAVAILABLE`    | Gateway·Member 조회 실패 또는 응답 확인 불가                                                        |

오류 본문에는 숫자 `code`, 문자열 `errorCode`와 `message`를 포함한다. `nickname` 필드 오류에는 `details` 배열에 `field`가 `nickname`인 항목과 `message`를 포함한다. 잘못된 JSON, JSON 객체가 아닌 본문, `415`, `503`에서는 `details`를 생략한다.

## 보호자 회원가입 (AUTH-005)

`POST /api/auth/signup/caregiver`

로그인 없이 호출할 수 있다. 애플리케이션 수준의 가입 호출 제한은 현재 적용하지 않는다.

### 요청

`Content-Type: application/json`인 JSON 객체에 아래 필드를 전달한다. 신규 가입에는 모두 필수이며, 미완료 계정 재개에는 `emailVerificationProof`를 생략할 수 있다. 아이디·닉네임 중복 확인 결과는 프런트엔드의 가입 흐름에 사용하며, 서버에는 이메일 인증 증명값을 제출한다.

| 필드                     | 타입    | 입력 규칙                                                                                                                                                                           |
| ------------------------ | ------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `loginId`                | string  | [아이디 중복 확인](#아이디-중복-확인-auth-012)과 같은 검증·비교 기준을 적용한다.                                                                                                    |
| `name`                   | string  | 앞뒤 공백을 제거한 뒤 코드 포인트 기준 2~50자다. 이름 중간의 공백은 거부한다.                                                                                                       |
| `nickname`               | string  | [닉네임 중복 확인](#닉네임-중복-확인-auth-014)과 같은 검증·비교 기준을 적용한다.                                                                                                    |
| `password`               | string  | Unicode NFC 정규화 후 코드 포인트 기준 8~64자다. 앞뒤 공백을 보존하며, 제어 문자가 포함되거나 공백만 있는 값은 거부한다. 아이디와 대소문자를 무시하고 비교했을 때 같으면 거부한다. |
| `phoneNumber`            | string  | `010`으로 시작하는 ASCII 숫자 11자리다.                                                                                                                                             |
| `gender`                 | string  | `MALE`, `FEMALE`, `UNKNOWN` 중 하나다.                                                                                                                                              |
| `birthDate`              | string  | `YYYY-MM-DD` 형식의 실제 날짜다. MySQL `DATE` 범위에 맞춰 `1000-01-01`부터 `Asia/Seoul` 기준 오늘까지 허용한다.                                                                     |
| `address`                | string  | 공백만으로 이뤄진 값을 거부하며 코드 포인트 기준 최대 255자다. 입력을 그대로 저장한다.                                                                                              |
| `termsAgreed`            | boolean | `true`만 허용한다.                                                                                                                                                                  |
| `email`                  | string  | [이메일 인증](#보호자-가입-이메일-인증-auth-006)과 같은 정규화와 비교 기준을 적용한다.                                                                                              |
| `emailVerificationProof` | string  | 이메일 인증번호 검증 응답에서 받은 가입 증명값을 그대로 전달한다.                                                                                                                   |

### 응답

계정 상태 `ACTIVE`와 사용자 유형 `CAREGIVER`를 서버에서 설정한다. `svc_identity`의 세 테이블을 `profile_setup_status=PENDING`으로 커밋한 뒤 Gateway를 경유해 Member 프로필을 생성한다. Member가 `201` 또는 기존 UUID의 `204`를 반환하고 `COMPLETED`를 저장하면 `201 Created`다. 일시 장애·응답 유실·연동 미설정은 `PENDING`을 유지하고 `202 Accepted`를 반환한다. 두 응답의 `code`는 HTTP 상태와 같고 `data` 구조는 아래와 같다. 닉네임 충돌은 상태를 `NICKNAME_CONFLICT`로 커밋한 뒤 `409 NICKNAME_ALREADY_EXISTS`다. 그 밖의 확정 거부(`400`, 닉네임 외 `409`)는 프로필이 없으면 상태를 `REJECTED`로 커밋한 뒤 `503 SERVICE_UNAVAILABLE`이다.

| `data` 필드 | 타입   | 의미                                               |
| ----------- | ------ | -------------------------------------------------- |
| `uuid`      | string | `account.uuid`에 저장한 공개 계정 UUID             |
| `loginId`   | string | `login_credential.login_id`에 저장한 로그인 아이디 |
| `nickname`  | string | `user_profile.nickname`에 저장한 닉네임            |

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

| HTTP 상태 | `errorCode`                         | 조건                                                                                                    |
| --------- | ----------------------------------- | ------------------------------------------------------------------------------------------------------- |
| `400`     | `VALIDATION_FAILED`                 | 필수 필드 누락·타입·형식 오류, 잘못된 JSON 또는 JSON 객체가 아닌 본문                                   |
| `400`     | `EMAIL_VERIFICATION_PROOF_INVALID`  | 가입 증명값 형식이 잘못됐거나, 증명이 없거나 이미 소비됐거나 만료됐거나, 보호자 가입 목적의 증명이 아님 |
| `400`     | `EMAIL_VERIFICATION_EMAIL_MISMATCH` | 유효하고 만료되지 않은 보호자 가입 증명의 인증 이메일이 요청 이메일과 다름                              |
| `409`     | `LOGIN_ID_ALREADY_EXISTS`           | 아이디가 이미 등록됨                                                                                    |
| `409`     | `NICKNAME_ALREADY_EXISTS`           | 닉네임이 이미 등록됨                                                                                    |
| `409`     | `EMAIL_ALREADY_EXISTS`              | 이메일이 이미 등록됨                                                                                    |
| `413`     | `REQUEST_BODY_TOO_LARGE`            | 공통 요청 본문 한도 초과                                                                                |
| `415`     | `UNSUPPORTED_MEDIA_TYPE`            | `Content-Type`이 누락되거나 `application/json`이 아님                                                   |
| `503`     | `SERVICE_UNAVAILABLE`               | 같은 가입 증명을 다른 요청이 처리 중이거나 Redis 또는 MySQL 처리 실패, Member의 프로필 생성 거부         |

오류 본문에는 숫자 `code`, 문자열 `errorCode`와 `message`를 포함한다. 필드 검증 오류에는 `details` 배열에 해당 필드의 `field`와 `message`를 담는다. 비밀번호가 아이디와 같아서 거부되면 `password` 필드의 메시지는 `비밀번호는 아이디와 달라야 합니다.`다. 잘못된 JSON 및 필드를 식별할 수 없는 오류와 증명·중복·의존성 오류에는 `details`를 생략한다.

`EMAIL_VERIFICATION_EMAIL_MISMATCH`의 메시지는 `가입 이메일이 인증한 이메일과 다릅니다. 인증한 이메일로 수정하거나 변경한 이메일로 다시 인증해 주세요.`다. 응답에는 증명에 저장된 이메일을 포함하지 않는다.

### 저장과 재시도

- 신규 가입은 Redis 증명의 목적·이메일·만료 조건을 확인하고 처리권을 원자적으로 획득한 뒤 비밀번호를 해싱하고 MySQL에 저장한다. 처리권과 증명의 TTL은 연장하지 않는다. MySQL 커밋 전 실패는 기존 증명·처리권 해제 정책을 유지한다. 이메일·아이디 유일성은 MySQL이 보장한다.
- MySQL 커밋 후 증명을 소비한다. 소비 실패 시에도 저장된 계정을 유지한다. 이후 Member 생성은 별도 트랜잭션이며 계정 UUID와 초기 닉네임을 전달한다. `user_profile.nickname`은 초기 가입값이며 Member PATCH 이후 현재 닉네임의 원본으로 사용하지 않는다.
- `PENDING`은 기본 15초 간격의 자동 작업이 같은 UUID·닉네임으로 재시도한다. 계정 ID 기준으로 최대 100개씩 순회하며 실패한 계정 뒤의 계정도 처리한다. 프로세스를 재시작해도 MySQL에서 미완료 상태를 다시 읽는다. 닉네임 충돌과 `REJECTED`는 자동 재시도하지 않는다. 소셜 가입은 재요청 경로가 없으므로 확정 거부도 `PENDING`으로 두고 자동 재시도한다.
- 기존 아이디의 재요청은 비밀번호와 정규화한 이메일, 활성·미삭제·미완료 상태를 확인한다. 실패는 `409 LOGIN_ID_ALREADY_EXISTS`다. 이메일·활성·미삭제·미완료 조건을 먼저 확인하고, 거부되는 요청에는 비밀번호 검증을 수행하지 않는다. 완료 계정은 가입으로 변경하지 않는다. 이 경로에서는 이메일 증명을 다시 요구하지 않는다.
- 충돌 계정은 같은 가입 API에 기존 가입 정보를 보내되 닉네임만 바꿔 이어간다. 증명은 생략하거나 이전 값을 보내도 된다. 저장된 계정 개인정보·비밀번호는 변경하지 않는다. 새로운 증명·계정 UUID를 만들지 않는다. `PENDING` 재요청은 결과가 불확실한 기존 생성의 닉네임을 유지한다.
- 계정 행 잠금으로 요청·자동 재시도를 직렬화하고 Member 호출과 상태 커밋을 보호한다. HTTP 연결 제한은 1초, 응답 제한은 2초다. Member 생성 후 Auth 커밋 실패·응답 유실 시 다음 시도의 Member `204`로 완료를 확인한다.
- 로그인은 `ACTIVE`, 미삭제, `profile_setup_status`가 `COMPLETED` 또는 `PENDING`일 때 허용한다. `NICKNAME_CONFLICT`·`REJECTED`는 같은 정보로 가입을 재요청해 완료해야 한다. 기존 계정은 V3에서 `COMPLETED`로 표시해 기존 로그인 동작을 유지하지만 Member 프로필은 이관하지 않으므로 조회·수정은 `404 PROFILE_NOT_FOUND`일 수 있다.


프로필 자동 재시도는 순회 시작 시 활성·미삭제 대기 계정의 최대 ID를 고정하고 해당 범위만 처리한다. 최대 ID까지 처리했거나 범위 내 남은 계정이 배치 크기보다 적으면 커서와 상한을 초기화한다. 순회 중 추가된 계정은 다음 순회에 포함하므로 신규 대기 계정이 계속 늘어도 앞선 실패 계정으로 돌아온다. 범위 조회에 실패하면 기존 커서와 상한을 유지한다.

### Member 호출 자격과 설정 (#40)

Auth는 `AUTH_MEMBER_GATEWAY_URL`의 Gateway origin으로 호출한다. 기본적으로 HTTPS와 로컬 루프백 HTTP를 허용한다. `AUTH_MEMBER_ALLOW_INTERNAL_HTTP`는 기본 `false`이며, `true`일 때 명시한 Docker 내부 Gateway origin의 HTTP도 허용한다. 경로·userinfo·query·fragment가 있는 origin과 redirect는 허용하지 않는다. HTTP 서비스 키는 암호화되지 않으므로 격리된 Docker 네트워크를 전제로 한다. 전용 `AUTH_MEMBER_SERVICE_KEY`를 `X-Auth-Service-Key` 하나에 담는다. 공백·쉼표 없는 출력 가능한 ASCII 32바이트 이상이며 Gateway의 `GATEWAY_AUTH_SERVICE_KEY`와 일치해야 한다. 다른 용도의 키와 분리한다. 값·JWT를 로그에 남기지 않는다.

- 생성: `POST /member-service/api/internal/profiles/{accountId}`, 본문 `{"nickname":"초코보호자","loginId":"caregiver01"}`. 소셜 가입은 `loginId`를 `null`로 보내며, Member는 일반 계정의 handle을 loginId로, 소셜 계정의 handle을 accountId로 정한다(#88). Member 프로필 handle 도입(louie-kury/KJH-member-service#53)이 먼저 배포되어야 한다.
- 중복 조회: `GET /member-service/api/internal/nicknames/availability?nickname=Hello`.
- Auth는 내부 JWT를 만들거나 보관하지 않는다. Gateway가 호출마다 `sub=auth-service`, `aud=["member-service"]`, 생성 `profiles:create` 또는 조회 `nicknames:read`와 60초 수명의 내부 JWT를 발급한다.
- 연결 설정이 없으면 가입 프로필은 대기하고 닉네임 조회는 `503`이다. 주입한 URL·키의 형식이 잘못되면 시작을 거부한다. 조회 장애·잘못된 응답을 사용 가능으로 처리하지 않는다.
- `AUTH_MEMBER_RETRY_ENABLED` 기본값은 `true`, `AUTH_MEMBER_RETRY_DELAY_MS`는 `15000`이다. 검증에서만 재시도를 끌 수 있으며 배포에서는 활성화한다.

## Gateway 로그인·JWKS 인계 (#35)

이 표는 현재 Auth 발급·공개키 제공 계약이다. Gateway 검증·공개 API 목록·사용자 ID 전달과 BFF 구현은 별도 작업이다.

| 항목 | 현재 계약 |
| --- | --- |
| 로그인 | `POST /api/auth/login`, JSON 문자열 `loginId`·`password`. `AUTH_LOGIN_JWT_ENABLED=true`와 JWT 키 설정이 필요하다. |
| 응답 | 성공 200, `Cache-Control: no-store`, `data.accessToken`·`data.refreshToken`. 두 토큰은 BFF 서버에서 보관하며 브라우저에 반환하지 않는다. |
| 서명·키 선택 | RS256, JWT 헤더 `kid`로 신뢰한 JWKS의 공개 RSA 키를 선택한다. |
| 클레임 | `iss`는 합의한 HTTPS issuer, `aud`는 합의한 audience를 담은 배열, `sub`는 `account.uuid` 문자열, `iat`·`exp`는 발급·만료 시각이다. `exp - iat`는 현재 테스트용으로 86400초(24시간)다. 배포 목표는 900초(15분)이며 배포 전에 발급 수명을 변경한다. Gateway는 고정 수명을 가정하지 않고 JWT의 `exp`를 검증한다. |
| 내부 JWKS | `GET /.well-known/jwks.json`, 로그인 기능 활성화 시 표준 `keys` 객체와 공개키만 반환한다. 내부 Compose 주소 후보는 `http://auth-service:8080/.well-known/jwks.json`이며 실제 네트워크에서 연결 가능 여부를 확인한다. |
| 경로 공개 범위 | 로그인은 자격 증명으로 인증하며 출처·IP 조건은 [로그인 호출 계약](#로그인-ip-전달)을 따른다. 내부 JWKS 조회는 사용자 Access Token 없이 제공되며 Gateway 외부 라우트 추가를 의미하지 않는다. |
| 실패 | 잘못된 자격 증명 401, 저장소·서명 실패 503. 상세 입력 오류와 응답은 아래 로그인 계약을 따른다. |

Gateway는 설정된 JWKS 주소로 키를 조회하고 RS256·서명·issuer·audience·만료를 검증한다. 실제 issuer·audience·active kid·JWKS 주소는 배포 환경 확정값으로 함께 전달한다. Docker 프로필의 통합 OpenAPI에서 JWKS 작업을 제외해도 실제 내부 JWKS 엔드포인트는 활성화 조건에 따라 존재한다.

이번 개발 서버의 준비값은 issuer `https://auth.dev.example.invalid`, audience `gateway-dev`, active kid `auth-dev-01`이다. issuer는 식별값이며 실제 JWKS 접속 주소와 다르다. 내부 JWKS 주소 후보와 네트워크 접근성은 서버에서 별도로 확인한다. 기본 비활성화를 유지하며 서버 키·호출 경로 준비 후 활성화한다. [설정 적용 절차](../README.md#개발-서버-pc-적용)

확인한 Gateway 로컬 구현은 Access Token을 HMAC 공유키로 검증하고 `type=access`·`loginId`·`jti`를 요구한다. Auth의 현재 JWT는 RS256이며 해당 세 필드를 발급하지 않으므로 설정값만 바꿔서는 호환되지 않는다. Gateway의 JWKS 조회·RS256 검증·필수 클레임 검사와 폐기 조회 계약을 별도 작업에서 맞춰야 한다. `X-Internal-Token` 발급은 Gateway→업무 서비스의 별도 계약이며 Access Token 검증 방식 변경과 구분한다. Auth가 Gateway에 맞춰 임의의 클레임이나 다른 서명 방식을 추가하지 않는다.

로그인 JWT에 `sid`를 발급하고 Auth 세션 확인·로그아웃을 제공한다(#56). Refresh Token 갱신·Rotation·재사용 탐지는 #103에서 구현했다. 같은 작업 키의 60초 재응답은 #105에서 구현했다. Gateway·BFF 연동에 의한 즉시 차단은 후속 구현이다. #35 배포 확인을 해당 기능의 완료로 해석하지 않는다. Gateway 경유 호출의 범위는 [로그인 호출 계약](#로그인-ip-전달)을 따른다.

## 로그인 (AUTH-001)

`POST /api/auth/login`

`AUTH_LOGIN_JWT_ENABLED=true`일 때 로그인과 JWKS 경로를 등록한다. 활성화하려면 JWT 설정이 필요하다. [JWT 설정과 키 교체](security.md#로그인-jwt-설정과-키-교체)

호출자는 `application/json` 본문에 문자열 `loginId`와 `password`를 전달한다. 본문은 실제 읽은 바이트 기준 최대 16 KiB다.

- `loginId`는 ASCII 영문과 숫자 4~20자다. 비교 시 대소문자를 구분하지 않는다.
- `password`는 짝이 없는 UTF-16 서로게이트를 포함하면 `400 VALIDATION_FAILED`로 거부한다. 정상적인 보조 평면 문자는 허용하고, NFC 정규화 시 대소문자와 앞뒤 공백을 보존한다. 가입 비밀번호의 길이와 구성 규칙은 적용하지 않는다.

성공 응답은 `200 OK`와 `Cache-Control: no-store`를 사용한다. 본문의 `code`는 `200`이며 `data.accessToken`과 `data.refreshToken`은 문자열이다. 세션 ID·각 만료 시각·기존 세션 교체 여부도 반환한다. 전체 필드는 아래 로그인 계약을 따른다. Refresh Token 갱신은 아직 구현되지 않았으며 AUTH-003에서 제공할 예정이다.

연동 시 Next.js BFF는 토큰을 서버에서 관리하고 브라우저에 세션 쿠키를 제공한다. 보호 요청에서는 Access JWT를 Gateway에 그대로 전달한다. Next.js와 Gateway 구현은 별도 작업이며 연동 방식은 23번 이슈에서 검토한다.

실패 응답은 `code`, `errorCode`, `message`를 사용한다. 필드를 식별할 수 있는 400 오류는 `details`에 필드 이름과 메시지를 담는다. 401의 메시지는 `아이디 또는 비밀번호를 확인해 주세요.`다.

| HTTP 상태 | `errorCode`                | 조건                                                                           |
| --------- | -------------------------- | ------------------------------------------------------------------------------ |
| `400`     | `VALIDATION_FAILED`        | 요청 필드 누락·타입·형식 오류, 잘못된 JSON 또는 JSON 객체가 아닌 본문          |
| `401`     | `INVALID_CREDENTIALS`      | 아이디 또는 비밀번호 불일치, 로그인 불가 계정, 저장 직전 자격 증명 재확인 실패 |
| `413`     | `REQUEST_BODY_TOO_LARGE`   | 본문이 16 KiB를 초과함                                                         |
| `415`     | `UNSUPPORTED_MEDIA_TYPE`   | `Content-Type`이 누락되거나 `application/json`이 아님                          |
| `503`     | `SERVICE_UNAVAILABLE`      | MySQL·Redis 처리 또는 Access JWT 서명 실패                                     |

Refresh Token의 Redis 저장이 확인되지 않으면 503을 반환하고 토큰을 응답에 포함하지 않는다. 이때 먼저 커밋된 비밀번호 재해싱 결과는 유지한다. [로그인 저장 경계](database.md#로그인-저장-경계-auth-001)

### 로그인 IP 전달

- 개발·운영 모두에서 로그인 신뢰 피어·클라이언트 IP 검증과 IP별 요청 횟수 제한을 적용하지 않는다. IP별 반복 로그인 시도 방어가 없어지는 점을 인지하고 결정한 정책이다.
- Auth 로그인은 BFF 전용 헤더나 `X-Client-IP` 없이 처리한다. 피어 주소와 전달 IP 헤더의 누락·오류·중복은 로그인 결과에 영향을 주지 않으며, 해당 값을 신원 확인이나 로그인 한도 계산에 사용하지 않는다. 로그인 전용 403·429 응답은 제거한다.
- `AUTH_LOGIN_TRUSTED_PEERS`는 더 이상 사용하지 않는다. 로그인·JWKS 활성화와 JWT 설정, 계정·비밀번호 검증, 토큰 발급·저장 장애 처리는 유지한다.
- 별도 계정별 로그인 제한은 후속 목표다. AUTH-006 이메일 인증의 현재 IP 정책은 [Gateway 내부 인터페이스](#gateway-내부-인터페이스)를 따른다.
- Auth 직접 호출과 Gateway 경유 호출을 구분한다. Gateway의 기존 BFF 전용 제한은 이번 Auth 변경에 포함하지 않으므로 Swagger·Postman의 Gateway 직접 로그인 허용은 별도 변경·검증이 필요하다.

### 공개 서명 키 조회

`GET /.well-known/jwks.json`

JWT 설정을 활성화하면 `200 OK` 응답 본문에 표준 JWKS 객체인 `{"keys":[...]}`를 반환한다. `keys`에는 공개 RSA 키만 포함한다. 각 키에는 `kid`가 있으며, Gateway는 JWT 헤더의 `kid`로 서명 검증 키를 선택한다. [JWT 설정과 키 교체](security.md#로그인-jwt-설정과-키-교체)

## Gateway 내부 인터페이스

보호 요청(AUTH-002)의 내부 인터페이스는 [아키텍처](architecture.md)와 [보안 정책](security.md)에 정의된 경계를 따른다. 사용자 ID의 전달 필드와 값 형식은 인터페이스가 확정되면 이 문서에 명시한다.

AUTH-006 이메일 인증번호 발송·검증·증명 폐기는 `X-Client-IP`와 직접 연결 IP를 사용하지 않는다. 신뢰 Gateway 설정과 IP별 발송·검증 제한은 제거했다. 헤더 누락·변조·중복과 피어 주소는 처리 결과에 영향을 주지 않는다. 이메일별·전체 발송 제한, 코드 시도 제한·만료·HMAC과 증명 보호는 유지한다. 외부 Gateway/BFF의 호출 제한은 이 Auth 변경과 별개다.

## 세션 연동의 합의된 원칙

**상태: Auth 세션 생성·확인·로그아웃 구현. Gateway·BFF 연동은 별도 작업**

현재 로그인 응답은 data.accessToken·data.refreshToken·data.sessionId·data.accessTokenExpiresAt·data.sessionExpiresAt·data.replacedPreviousSession을 포함한다. 아래 로그인 계약은 현재 구현이며 갱신은 후속 구현이다.

### 구성요소 사이의 전달 정보

| 흐름 | 전달 정보 | 처리 |
| --- | --- | --- |
| Auth → Gateway → BFF | 토큰, Auth 세션 ID, 만료 정보 | 아래 로그인·갱신 목표 응답 사용 |
| BFF → 브라우저 | BFF가 별도로 생성한 세션 ID 쿠키 | Auth 세션 ID·토큰을 브라우저의 인증 쿠키로 사용하지 않음 |
| BFF → Gateway | Access JWT | BFF 세션 ID로 Redis에서 토큰 조회 |
| Gateway → Auth | 검증한 JWT의 sub·sid | Auth 내부 API로 세션 활성 여부 확인 |
| Gateway → 대상 서비스 | 검증된 사용자 ID | JWT·세션 확인 후 전달, 대상 서비스가 업무 인가 |

### JWT 식별 정보

JWT payload는 JSON 객체다. **Auth 세션 ID = sid**이며, BFF 세션 ID와는 별개다.

| 클레임 | 값 형식 | 의미 |
| --- | --- | --- |
| sub | 문자열 | 계정 UUID |
| sid | 문자열 | Auth 세션 ID |
| iss | 문자열 | 발급자 |
| iat·exp | 숫자 | 발급·만료 시각, 초 단위 Unix 시간 |
| aud | 문자열 또는 문자열 배열 | 대상. 기존 발급 구현과 표현을 맞춤 |

## 세션 상태 확인 API

**상태: Auth 구현 완료(#56). Gateway 호출 연동·실제 배포 검증은 별도 작업**

| 항목 | 계약 |
| --- | --- |
| 호출 방향 | Gateway → Auth 내부 주소 |
| 메서드·경로 | POST /internal/auth/sessions/check |
| 외부 공개 | 하지 않음. 외부 서비스 접두사 라우팅을 거치지 않음 |
| 요청 형식 | Content-Type: application/json |
| 호출 인증 | X-Auth-Internal-Key 헤더에 Gateway–Auth 전용 비밀값 |
| 응답 캐시 | 모든 응답에 Cache-Control: no-store |

### 요청

```json
{
  "accountId": "검증한 JWT의 sub",
  "sessionId": "검증한 JWT의 sid"
}
```

| 필드 | 필수 | 형식·출처 |
| --- | --- | --- |
| accountId | 예 | 계정 UUID 문자열. 검증한 JWT의 sub |
| sessionId | 예 | Auth 세션 ID 문자열. 검증한 JWT의 sid |

Gateway는 JWT 서명·클레임 검증을 통과한 값만 전달하며 Access Token 원문은 다시 보내지 않는다.

Auth는 요청 형식과 내부 호출자를 확인한 뒤 다음 조건을 **모두 충족할 때만 활성**으로 판단한다.

- 계정과 세션이 일치한다.
- 해당 계정의 현재 활성 세션이다.
- 세션 절대 만료 전이다.

### 정상 조회 응답

활성·비활성 모두 **조회 성공이므로 HTTP 200**과 기존 성공 응답 형식을 사용한다.

**활성 세션**

```json
{
  "code": 200,
  "data": {
    "active": true,
    "reason": null
  }
}
```

**비활성 세션**

```json
{
  "code": 200,
  "data": {
    "active": false,
    "reason": "SESSION_REPLACED"
  }
}
```

| reason | 의미 |
| --- | --- |
| SESSION_REPLACED | 새 로그인으로 종료 |
| SESSION_LOGGED_OUT | 로그아웃으로 종료 |
| SESSION_COMPROMISED | Refresh Token 재사용 탐지로 종료 |
| SESSION_EXPIRED | 세션 절대 만료 |
| SESSION_INVALID | 부재·계정 불일치 또는 기록 정리로 상세 사유 확인 불가 |

종료 기록은 해당 세션의 원래 절대 만료 시각까지 보존한다. 종료 사유를 알 수 없거나 보존 기한이 지나 기록이 정리된 경우에는 추정하지 않고 SESSION_INVALID를 사용한다. 로그아웃·Rotation의 reason은 해당 후속 구현에서도 사용한다.

### 오류 응답과 Gateway 처리

오류 응답은 기존 code·errorCode·message 형식을 사용한다. code는 HTTP 상태와 일치하며, 식별 가능한 필드 오류에는 details 배열을 포함한다.

**Auth의 조회 장애 예시 — HTTP 503**

```json
{
  "code": 503,
  "errorCode": "SERVICE_UNAVAILABLE",
  "message": "일시적으로 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요."
}
```

| Auth 응답·상태 | 내부 오류 코드 | Gateway의 원래 보호 요청 처리 |
| --- | --- | --- |
| 200, active=true | 해당 없음 | 대상 서비스 호출 |
| 200, active=false | data.reason | 401, reason을 errorCode로 사용 |
| 400 | VALIDATION_FAILED | 503 SERVICE_UNAVAILABLE |
| 403 | REQUEST_SOURCE_UNTRUSTED | 503 SERVICE_UNAVAILABLE |
| 503 | SERVICE_UNAVAILABLE | 503 SERVICE_UNAVAILABLE |
| 그 밖의 비정상 응답·예상 밖 상태·해석 불가·연결 실패·시간 초과 | 원인을 구분해 내부 기록 | 503 SERVICE_UNAVAILABLE |

Gateway도 같은 오류 응답 형식을 사용한다. **내부 인증·설정 오류를 사용자 인증 실패로 노출하지 않는다.**

### BFF의 응답별 동작

| 보호 요청 결과 | BFF 동작 |
| --- | --- |
| 세션 비활성 401 | 해당 BFF 세션·쿠키 정리, reason에 맞게 재로그인 안내 |
| ACCESS_TOKEN_EXPIRED | 세션을 삭제하지 않고 후속 갱신 절차로 연결 |
| 상태 확인 불가 503 | 세션·쿠키·토큰 보존, 일시 장애로 처리 |

세션 비활성 안내는 새 로그인·로그아웃·보안상 종료·만료·확인 불가 사유를 구분한다. 다른 JWT 검증 오류와 갱신 절차의 상세 계약은 별도로 정한다.

### 즉시 차단의 적용 범위

- 활성 판정을 캐시하지 않고 매 보호 요청에서 확인한다.
- 세션 종료 반영 후 상태를 확인하는 요청부터 거부한다.
- 확인을 이미 통과한 실행 중 요청은 취소하지 않는다.

### 내부 호출 인증과 시간 제한

| 항목 | 확정 내용 |
| --- | --- |
| 전송·접근 | 같은 호스트 내부 Docker 네트워크(`http://auth-service:8080`) + 전용 비밀값. 포트 외부 비공개. Auth를 Gateway와 다른 호스트로 분리하면 TLS 필수 |
| 비밀값 분리 | BFF–Gateway 비밀값과 재사용하지 않음 |
| 비밀값 주입·보호 | 환경 설정으로 주입, 저장소·요청 로그에 기록하지 않음 |
| 헤더 처리 | 외부 입력의 내부 인증 헤더를 전달하지 않고 Gateway가 자체 값 설정 |
| 비밀값 교체 | 새 값·이전 값 함께 허용 → 전환 확인 → 이전 값 폐기 |
| 연결 제한 | 200ms |
| 전체 세션 확인 제한 | 연결·응답 처리 포함 500ms |
| 자동 재시도 | 하지 않음 |
| HTTP 연결 | 재사용 |
| 활성 판정 캐시 | 사용하지 않음 |
| Auth 조회 대상 | Redis primary |

시간 제한은 **같은 AWS 리전의 내부 통신을 전제로 한 초기값**이다. 실제 지연을 측정해 조정하며, 대상 서비스의 업무 처리 제한 시간과는 별개다.

### 세션 연동에서 추가로 확정할 계약

이전에 미정이던 로그인·갱신·로그아웃의 동작은 아래 계약으로 합의했다. 남은 구현·운영 세부 사항은 [후속 설계 항목](#세션-구현과-운영에서-추가로-정할-사항)을 따른다.

## 로그인·갱신·로그아웃의 목표 계약

**상태: 로그인 세션·로그아웃·갱신·Rotation·재사용 탐지는 Auth에 구현(#103). 같은 작업 키의 재응답(멱등 재응답)은 구현 전**

로그인·로그아웃은 아래 계약을 사용한다. Gateway·BFF 연동과 갱신은 후속 작업이다.

### 토큰을 받는 주체

| 구간 | 전달 정보 | 주의점 |
| --- | --- | --- |
| Auth → Gateway → BFF | Access Token·Refresh Token·Auth 세션 정보 | 서버 간 응답. 토큰은 BFF의 Redis에 저장 |
| BFF → 브라우저 | BFF 세션 ID 쿠키, 로그인 성공·세션 교체 안내 | Auth 응답을 그대로 전달하지 않음. 토큰은 응답 본문·쿠키에 포함하지 않음 |

로그인·갱신·로그아웃은 **BFF를 인증한 Gateway 경로에서만 호출**한다. 사용자 Access Token이 불필요한 API도 아무 호출자에게나 공개하는 것은 아니다. 외부 입력으로 BFF 인증을 우회할 수 없도록 Gateway와 Auth의 직접 접근 경로를 제한한다.

### 로그인 — POST /api/auth/login

요청의 loginId·password와 현재 입력 검증 계약은 유지한다. 아래는 **Auth가 BFF에 반환할 목표 응답**이다.

```json
{
  "code": 200,
  "data": {
    "accessToken": "...",
    "refreshToken": "...",
    "sessionId": "Auth 세션 ID",
    "accessTokenExpiresAt": "2026-12-02T12:15:00Z",
    "sessionExpiresAt": "2026-12-09T12:00:00Z",
    "replacedPreviousSession": true
  }
}
```

| 필드 | 의미 |
| --- | --- |
| accessToken·refreshToken | BFF가 Redis에 보관할 토큰 |
| sessionId | JWT의 sid와 같은 Auth 세션 ID |
| accessTokenExpiresAt | Access Token 만료 시각 |
| sessionExpiresAt | 최초 로그인 성공부터 최대 7일인 절대 만료 시각 |
| replacedPreviousSession | 이번 로그인으로 기존 활성 세션을 교체했는지 여부 |

- 시각은 UTC ISO 8601 문자열로 통일한다.
- 기존 세션 종료와 새 세션 활성화는 원자적으로 처리한다. **마지막으로 반영된 로그인만 활성**이다.
- 새 로그인 화면은 replacedPreviousSession으로 교체 사실을 안내한다. 이전 세션은 다음 요청의 SESSION_REPLACED로 안내하며 실시간 알림 연결은 추가하지 않는다.
- 로그인은 자동 재시도하지 않는다. 응답을 잃어도 서버에 로그인 결과가 반영됐을 수 있다. 사용자가 다시 로그인하면 새로운 로그인 작업으로 처리한다.

### 갱신 — POST /api/auth/refresh

| 항목 | 계약 |
| --- | --- |
| 인증 | 인증된 BFF→Gateway 경로 + Refresh Token. 만료된 Access Token을 요구하지 않음 |
| 헤더 | Content-Type: application/json, Idempotency-Key: 갱신 작업별 새 무작위 값 |
| 성공 | HTTP 200, 새 Access Token·Refresh Token 발급 |
| 세션 수명 | Auth 세션 ID와 기존 sessionExpiresAt 유지. 조회·갱신으로 연장하지 않음 |

```json
{
  "refreshToken": "..."
}
```

성공 응답은 로그인 응답의 **replacedPreviousSession을 제외한 data 필드**를 사용한다. BFF에만 반환하고 브라우저에 전달하지 않는다.

### 동시 갱신·응답 유실·재사용

**한 번의 갱신 작업은 동일한 Refresh Token과 Idempotency-Key로 식별한다.** 작업 키는 인증된 호출자·대상 세션·입력 토큰에 연결하며, 키만 같다고 다른 요청을 동일 작업으로 취급하지 않는다.

| 상황 | 처리 |
| --- | --- |
| 같은 BFF 세션에서 여러 요청이 갱신 필요 | BFF가 Redis를 이용해 갱신 하나만 실행, 나머지는 저장된 결과 공유 |
| 갱신 성공 응답 유실·저장 결과 불명확 | 같은 토큰·작업 키로 60초 재시도 보장 범위 안에서 제한적으로 재시도 |
| 동일 작업 재시도 | 최초 갱신 성공부터 60초 동안 같은 결과 반환. 추가 Rotation·수명 연장 없음 |
| 사용된 토큰 + 다른 작업 키 | 재사용 탐지, 해당 활성 세션 종료 |
| 60초 이후 사용된 토큰 재제출 | 재사용으로 처리 |
| 종료된 이전 세션의 토큰 | 거부. 현재 활성 세션은 유지 |
| 임의의 잘못된 토큰 | 거부. 다른 세션을 종료하지 않음 |

- Auth는 재응답용 토큰 결과를 **최대 60초 암호화해 임시 보관**한다. 검증용 Refresh Token은 계속 해시로 보관한다.
- Rotation과 재응답 정보의 반영은 원자적으로 처리한다. 부분 성공으로 재시도 결과가 달라지지 않도록 한다.
- 재응답도 세션 종료·절대 만료를 우회하지 않는다. 로그아웃·세션 교체 뒤 이전 응답으로 세션을 복원하지 않는다.
- BFF는 Auth 세션 ID와 토큰 세대를 비교해 저장한다. 늦은 응답이 최신 토큰을 덮어쓰거나 종료된 BFF 세션을 복원하지 못하게 한다.
- 갱신의 재시도 횟수·시간 제한·미완료 작업 보존은 아래 표를 따른다. 60초를 넘겨 오래된 토큰을 자동 재제출하지 않는다.

이 재시도는 **BFF의 갱신 작업**에 대한 계약이다. Gateway→Auth 세션 상태 확인의 자동 재시도 없음 정책과 구분한다.

#### 갱신 재시도와 처리권

| 항목 | 확정 기준 | 선택 이유 |
| --- | --- | --- |
| 갱신 호출 제한 | 1회당 전체 2초 | 느린 갱신이 사용자 요청을 계속 점유하지 않도록 제한 |
| 재시도 대상 | 연결 실패·응답 유실·409·503 | 일시 실패·처리 중인 작업만 재확인 |
| 횟수·대기 | 최초 시도 뒤 최대 2회, 각각 200ms·500ms 대기 | 즉시 반복 호출을 피하면서 짧은 장애 회복 기회 제공 |
| 재시도 식별 | 같은 Refresh Token·Idempotency-Key 유지 | 정상 재시도를 새로운 Rotation·재사용 공격과 구분 |
| 재시도 소진 | 일시 장애 응답, 세션·미완료 작업 보존 | 서버에서 이미 성공했을 가능성이 있으므로 즉시 로그아웃하지 않음 |
| 다음 요청 | 60초 보장 기간 안에서는 기존 작업을 이어 처리 | 새 작업 키로 제출해 재사용 탐지를 일으키지 않음 |
| 60초 후에도 결과 불명확 | 오래된 토큰 자동 제출 중단, 재로그인 전환 | 보장 기간 밖의 토큰 재제출·불명확한 인증 상태 방지 |
| BFF 갱신 처리권 | 초기 만료 10초, 세션별 하나 | 3회 호출·대기를 수용하면서 중단된 작업이 무기한 막지 않게 함 |

- BFF는 외부 갱신 호출 전에 미완료 작업 키와 대상 토큰 세대를 저장한다. 재시작·처리권 만료 후에도 새 키를 만들지 않고 기존 작업을 이어간다.
- 서버의 60초 재응답 기간은 최초 갱신 성공부터 계산한다. 성공 시각을 모르는 BFF는 최초 호출 시각부터 60초를 보수적인 재시도 상한으로 사용한다.
- 처리권 만료 후에도 이전 작업은 실행 중일 수 있다. 결과 저장은 소유자·Auth 세션 ID·토큰 세대 조건을 확인하며, 이전 소유자는 새 처리권을 해제할 수 없다.
- 같은 세션의 다른 요청은 진행 중 결과를 공유하고 별도의 갱신을 시작하지 않는다. 대기 한도 후에도 결과를 얻지 못하면 일시 장애로 응답한다.
- 이 값들은 초기 운영값이며 지연·부하 검증으로 조정한다. 10초 처리권만으로 동시성 안전성을 보장하지 않는다.

### 로그아웃 — POST /api/auth/logout

```json
{
  "refreshToken": "..."
}
```

| 항목 | 계약 |
| --- | --- |
| 인증 | Gateway가 BFF 키·허용 피어를 검증한 BFF→Gateway 경로. Auth는 내부 키와 Access Token을 요구하지 않음 |
| 종료 대상 | Refresh Token으로 식별한 해당 세션만 종료 |
| 반복·부재 | 이미 종료·만료된 토큰, 없는 토큰도 동일 성공. 잘못된 요청 형식은 입력 오류로 구분 |
| 응답 유실 | 안전하게 재시도 가능 |
| 저장소 장애 | 503. 성공으로 처리하지 않음 |
| BFF 정리 | 종료 성공 확인 후 해당 토큰·세션·쿠키 정리 |

**성공 — HTTP 200**

```json
{
  "code": 200,
  "data": null
}
```

이전 세션의 로그아웃 요청이 현재 세션을 종료하지 않도록 대상 Auth 세션 ID를 비교한다.

로그아웃의 성공·오류 응답은 모두 `Cache-Control: no-store`를 반환한다. OpenAPI의 전용 `LogoutSuccess`는 정수 상수 `code: 200`과 `data: null`을 정의한다. 다른 API의 `EmptySuccess`는 변경하지 않는다.

| 로그아웃 HTTP | errorCode | 응답 의미 |
| --- | --- | --- |
| 400 | VALIDATION_FAILED | 필수값·타입·형식 오류 또는 잘못된 JSON. 필드 식별이 가능할 때만 details 제공 |
| 413 | REQUEST_BODY_TOO_LARGE | 실제 요청 본문 16 KiB 초과 |
| 415 | UNSUPPORTED_MEDIA_TYPE | Content-Type 누락 또는 application/json이 아닌 요청 |
| 503 | SERVICE_UNAVAILABLE | 세션 저장소 장애 또는 종료 결과 확인 불가. 성공으로 처리하지 않음 |
| 500 | INTERNAL_SERVER_ERROR | 예상하지 못한 내부 오류. 내부 예외 내용은 응답에 포함하지 않음 |

Swagger는 상태별 실제 code·errorCode·message 예시를 제공하며, 400은 details가 있는 필드 오류와 details가 생략되는 JSON 오류 예시를 구분한다.

로그아웃의 `X-Auth-Internal-Key` 헤더는 인증 근거로 사용하지 않는다. `/internal/auth/**`와 `/api/auth/bff-sessions` 및 하위 API의 내부 키 검증은 유지한다. 배포 전 [Gateway #78](https://github.com/louie-kury/gateway/issues/78)의 BFF 검증 적용과 실제 Auth 직접 접근 제한을 확인하고 근거를 남겨야 한다. Auth 호스트 포트 비공개만으로 같은 Docker 네트워크·우회 프록시·방화벽 경로의 차단을 보장하지 않으며, 미확인 또는 조건 미충족 시 배포를 보류한다. Next.js의 실제 로그아웃 호출 연결은 프런트엔드 후속 작업이다.

### 갱신·로그아웃 입력 제한

**대상: POST /api/auth/refresh, POST /api/auth/logout.** 로그아웃에는 아래 입력 계약을 적용한다. 갱신에도 같은 입력 계약을 적용하며 Idempotency-Key는 UUID 형식을 검사하며, 갱신에서는 같은 토큰·같은 키의 60초 재응답(#105)에 사용한다.

| 항목 | 계약 | 위반 시 |
| --- | --- | --- |
| Content-Type | application/json | 415 UNSUPPORTED_MEDIA_TYPE |
| 본문 크기 | 실제 읽은 바이트 기준 최대 16 KiB | 413 REQUEST_BODY_TOO_LARGE |
| 본문 형태 | JSON 객체 | 400 VALIDATION_FAILED |
| refreshToken | 필수 문자열, 32바이트 난수의 패딩 없는 Base64URL 표현 43자 | 400 VALIDATION_FAILED |
| Idempotency-Key | 갱신에 필수인 UUID. 갱신 작업마다 새 값, 같은 작업 재시도에서는 같은 값 | 400 VALIDATION_FAILED |
| Auth 세션 ID | UUID. 로그인 발급값·JWT sid·내부 확인의 sessionId에 같은 값 사용 | 내부 확인의 입력 형식 오류는 400 VALIDATION_FAILED |
| 추가 필드 | 기존 JSON 입력 처리 정책 유지 | 기존 처리 정책 따름 |

Refresh Token 생성 방식은 현재 구현을 유지한다. Auth 세션 ID는 기존에 미정이던 형식을 UUID로 확정한 것이다. 로그인 요청의 loginId·password 검증과 16 KiB 제한은 기존 계약을 유지한다.

**토큰 형식과 토큰의 존재·상태는 다르게 처리한다.**

| 제출한 Refresh Token | 갱신 | 로그아웃 |
| --- | --- | --- |
| 누락·타입·길이·인코딩 형식 오류 | 400 VALIDATION_FAILED | 400 VALIDATION_FAILED |
| 정상 형식이나 등록되지 않은 토큰 | 401 SESSION_INVALID | 200, data=null |
| 이미 종료·만료된 세션의 토큰 | 401, 해당 SESSION_* 사유 | 200, data=null |

위 정상 형식·부재의 성공은 로그아웃을 반복해도 같은 결과가 나오는 계약이다. 저장소 조회 실패를 부재로 간주해 성공시키지는 않는다.

### 오류와 BFF 처리

기존 code·errorCode·message와 필드 오류 details 컨벤션을 유지한다. 토큰을 다루는 응답은 Cache-Control: no-store를 사용한다.

| 결과 | BFF 동작 |
| --- | --- |
| Access Token 만료 | 갱신 절차로 연결 |
| 세션 종료·만료·재사용 탐지 | 해당 BFF 세션·쿠키·토큰 정리, 재로그인 안내 |
| 503·일시 장애 | 세션·쿠키·토큰 보존. 성공이나 로그아웃으로 처리하지 않음 |

#### HTTP 상태·오류 코드

본문의 code는 HTTP 상태와 같으며 오류 분기는 errorCode를 사용한다. 아래 표의 토큰 관련 401·409는 **갱신에 적용**한다. 로그아웃의 종료·만료·부재는 위 표대로 성공 처리한다.

| 상황 | HTTP | errorCode | BFF 처리 |
| --- | --- | --- | --- |
| 필수값·타입·형식 오류, 잘못된 JSON | 400 | VALIDATION_FAILED | 요청 오류 수정. 식별 가능한 필드에 details 제공 |
| BFF·내부 호출자 신뢰 검증 실패 | 403 | REQUEST_SOURCE_UNTRUSTED | 호출 인증·접근 경로 오류로 처리 |
| 갱신 세션 종료·만료 | 401 | 해당 SESSION_* 사유 | 해당 세션 정리, 재로그인 안내 |
| 정상 형식이나 알 수 없는 갱신 토큰 | 401 | SESSION_INVALID | 해당 BFF 세션 정리, 재로그인 안내 |
| 사용된 갱신 토큰의 재사용 탐지 | 401 | SESSION_COMPROMISED | 해당 활성 세션 종료·정리, 재로그인 안내 |
| 동일 갱신 작업이 아직 처리 중 | 409 | REFRESH_IN_PROGRESS | 세션·토큰·작업 키 보존. 새 갱신 작업을 만들지 않음 |
| 본문 크기 초과 | 413 | REQUEST_BODY_TOO_LARGE | 요청 크기 오류 수정 |
| 지원하지 않는 미디어 타입 | 415 | UNSUPPORTED_MEDIA_TYPE | Content-Type 오류 수정 |
| 저장소·서명·암호화 처리 장애 | 503 | SERVICE_UNAVAILABLE | 세션·토큰 보존. 성공·로그아웃으로 처리하지 않음 |

세션 종료 사유는 위 세션 확인 API의 SESSION_REPLACED·SESSION_LOGGED_OUT·SESSION_COMPROMISED·SESSION_EXPIRED·SESSION_INVALID를 재사용한다. 종료 기록 정리로 사유를 확인할 수 없으면 SESSION_INVALID다.

**예시: 같은 갱신 작업이 처리 중 — HTTP 409**

```json
{
  "code": 409,
  "errorCode": "REFRESH_IN_PROGRESS",
  "message": "토큰 갱신을 처리 중입니다. 잠시 후 다시 시도해 주세요."
}
```

필드 검증 오류는 기존 details 배열을 사용하고 비밀값·제출한 토큰을 오류 본문이나 로그에 포함하지 않는다. 재시도·진행 중 작업 공유는 위 갱신 재시도 표를 따른다.

### BFF 쿠키·CSRF

| 항목 | 계약 |
| --- | --- |
| 쿠키 값 | 별도의 BFF 세션 ID |
| 속성 | HttpOnly, Secure, SameSite=Lax, Path=/, Domain 미지정 |
| 수명 | Auth 세션 절대 만료 시각에 맞춤. 갱신으로 연장하지 않음 |
| 상태 변경 요청 | CSRF 토큰과 요청 출처 검증 |

### 암호화·보관·키 교체

| 항목 | 확정 기준 | 선택 이유 |
| --- | --- | --- |
| 결과 암호화 | AES-256-GCM | 재응답 토큰의 기밀성과 변조 탐지를 함께 제공 |
| 연결 검증 | 호출자·세션·입력 토큰·작업 키에 결과 연결 | 다른 작업의 결과로 바꿔치기하거나 잘못 재응답하지 않도록 함 |
| 키 보관 | AWS Secrets Manager. Redis·코드 저장소·로그에 보관하지 않음 | 암호문과 복호화 키의 접근 경계 분리 |
| 암호문 식별 | 키 ID 포함 | 교체 중인 키로도 기존 결과 복호화 가능 |
| 키 폐기 | 모든 인스턴스 전환 확인 후 이전 키로 만든 60초 결과가 모두 만료되면 폐기 | 진행 중인 정상 갱신 재시도 보장 |
| 현재·사용된 토큰 해시, 세션·종료 기록 | 해당 세션의 원래 절대 만료까지 | 재사용 탐지·이전 세션 구분과 사용자 안내 유지 |
| 암호화 재응답 결과 | 최초 성공부터 최대 60초, 세션 만료를 넘지 않음 | 응답 유실 복구에 필요한 기간만 민감한 결과 보관 |
| BFF 토큰·미완료 작업 | 세션 절대 만료를 넘지 않음 | 토큰 보관으로 7일 수명이 늘어나지 않도록 함 |

### 기존 토큰 전환·장애 복구

| 상황 | 기본 절차 | 선택 이유 |
| --- | --- | --- |
| 새 세션 모델 전환 | 짧은 점검 구간 → Auth·Gateway·BFF 계약 정합성 확인 → 재개. 기존 사용자는 재로그인 | 호환 분기와 구버전 우회 경로 없이 일관된 차단 적용 |
| 기존 토큰 | 새 세션으로 변환하지 않고 거부 | sid 없는 토큰에 활성 세션을 임의로 부여하지 않음 |
| Redis 상태 유실·과거 백업 복원 | 기존 세션을 무효화하고 재로그인 | 종료·Rotation 상태가 과거로 돌아가 토큰이 부활하는 문제 방지 |
| failover·복구 중 상태 보존 불확실 | 보호 요청 503 차단 → 기존 세션 전체 무효화 → 확인 후 재개 | 보안 상태가 불명확한 채 보호 요청을 허용하지 않음 |

차단·무효화·재개 절차는 배포 구성에 맞춰 구현하고 실제 failover로 검증한다. Redis primary 조회나 자동 failover 설정만으로 안전성이 확보됐다고 간주하지 않는다.

### 후속 구현 이슈와 의존 순서

| 순서 | 후속 이슈 범위 | 선행·완료 조건 |
| --- | --- | --- |
| 1 | Auth 단일 세션·sid·내부 상태 확인 | #25 계약. 세션 생성·교체·만료·종료 판정 검증 |
| 2 | Auth 갱신·로그아웃·재사용 탐지·암호화 재응답 | 1의 상태 모델 사용. 반복·경합·응답 유실 검증 |
| 3 | Gateway JWT·세션 확인·호출 인증·오류 변환 | 1의 내부 API 사용. 확인 불가 시 503 검증 |
| 4 | BFF 토큰 보관·갱신 조율·쿠키·CSRF | 1~3의 계약 사용. 토큰 비노출·조건부 저장 검증 |
| 5 | 통합 검증·Redis 장애 복구·전환 배포 | 1~4 통합. 경합·유실·failover·재로그인 전환 검증 |

**선택 이유:** 먼저 Auth 상태 모델을 고정하고 소비자인 Gateway·BFF를 연결해 계약 변경의 전파를 줄인다. 세 구성요소가 모두 준비되기 전에는 즉시 차단 기능이 완성됐다고 보지 않는다.

Eureka·통합 Swagger와 로그인 제한 변경은 별도 후속 작업이다. 위 표는 이슈 분할 계획이며 실제 이슈 번호는 생성 후 연결한다.

### 세션 구현과 운영에서 추가로 정할 사항

#25에서는 외부 동작·안전 조건·초기 운영값을 확정한다. 아래 항목은 확정 정책을 바꾸지 않는 범위에서 후속 구현 이슈가 구체화한다.

| 구분 | 구현·운영 세부 사항 |
| --- | --- |
| Redis | 키·자료구조·스크립트, 세대·소유권 조건부 연산, 차단·전체 세션 무효화 절차 |
| 암호화 | nonce·추가 인증 데이터·키 ID 형식, Secrets Manager 접근·캐시·배포별 키 교체 절차 |
| BFF | 쿠키 이름, CSRF 토큰 전달·검증, 브라우저 응답 필드·안내 문구·대기 예산 |
| 배포 | BFF–Gateway 외부 구간 TLS와 Auth 경로 접근 제한(Gateway–Auth 세션 확인은 [내부 호출 인증](#내부-호출-인증과-시간-제한)의 같은 호스트 기준, 호스트 분리 시 TLS 필수), 점검·재개 절차, 장애 감지·failover·복구 시험 방법 |

정책과 선택 이유의 전체 요약은 [ADR](adr/0003-session-identification-and-state-check.md#정책별-선택-이유)을 따른다.

## Swagger와 OpenAPI

이 문서에 API 계약을 기록하며, 애플리케이션은 모든 프로필에서 Swagger UI와 OpenAPI JSON을 제공한다. [조회 주소](../README.md#swagger-ui와-openapi)를 참고한다.

생성 명세에는 `/api/auth/**` API와 `/.well-known/jwks.json`을 포함한다. 로그인과 JWKS 명세는 로그인 기능이 비활성화되어도 표시된다. 다만 실제 경로는 `AUTH_LOGIN_JWT_ENABLED=true`와 로그인 실행 설정을 갖춘 경우에만 등록된다.

상태 코드별 응답·헤더·예시 구분은 OpenAPI와 Swagger 공식 가이드를 참고한다. [OpenAPI Responses Object](https://spec.openapis.org/oas/v3.1.2.html#responses-object) · [Swagger 응답 작성 가이드](https://swagger.io/docs/specification/v3_0/describing-responses/) · [Swagger 예시 작성 가이드](https://swagger.io/docs/specification/v3_0/adding-examples/)

## 미구현 API와 후속 작업

Auth 세션 식별·확인·로그아웃·갱신·Rotation·재사용 탐지는 구현했다. 같은 작업 키의 재응답과 Gateway·BFF 연동은 아직 구현 전이다. 보호 요청의 즉시 차단 완료 여부는 세 구성요소의 통합 검증으로 판단한다.

남은 세부 항목은 [구현·운영 후속 설계](#세션-구현과-운영에서-추가로-정할-사항)를 따른다. 현재 로그인 IP 검증·제한은 기존 계약을 유지하며, Eureka·통합 Swagger와 로그인 제한 변경은 별도 후속 작업이다.

## #56 구현과 연동 주의사항

- `AUTH_LOGIN_JWT_ENABLED=true`일 때 세션 발급·로그아웃·내부 상태 확인을 활성화한다. 기존 로그인·JWKS 활성화 조건을 유지한다.
- 테스트 편의를 위한 현재 Access Token 수명 24시간을 유지한다. 배포 목표는 15분이며 배포 전에 발급 코드에서 별도 변경한다. `accessTokenExpiresAt`은 실제 JWT의 `exp`와 같고 로그아웃 로직은 이 수명에 의존하지 않는다.
- `/internal/auth/**`와 `/api/auth/bff-sessions` 및 하위 API는 `X-Auth-Internal-Key`를 검증한다. 현재 키는 `AUTH_SESSION_INTERNAL_KEY`, 교체 중 이전 키는 선택값 `AUTH_SESSION_PREVIOUS_INTERNAL_KEY`로 주입한다. 키는 32~256자의 공백 없는 ASCII이며 추측 불가능한 전용 난수로 생성한다. 기능 활성화 상태에서 키 누락·형식 오류가 있으면 시작을 거부한다. 보호 API의 중복 헤더도 403이다. 로그아웃은 내부 키 검사를 제외한다.
- Gateway는 외부의 이 헤더를 제거하고 BFF 호출자를 인증한 뒤 보호 API에 자체 키를 주입해야 한다. 로그아웃 경로는 사용자 Access Token과 Auth 내부 키 없이 통과시키되 Gateway의 BFF 키·허용 피어 검증을 유지한다. 이 저장소 변경만으로 현재 Gateway에서 로그아웃이 통과하거나 즉시 차단된다고 보장하지 않는다.
- 내부 세션 확인 경로는 OpenAPI에서 숨기며 외부 라우트에 추가하지 않는다. 운영 Gateway는 같은 호스트 내부 Docker 네트워크의 `http://auth-service:8080` 또는 HTTPS 주소로만 호출하며(louie-kury/gateway#53), 포트 외부 비공개는 배포 환경에서 보장한다. 상태 확인과 로그아웃은 오류 응답에도 `Cache-Control: no-store`를 설정한다.
- Refresh Token은 32바이트를 패딩 없이 인코딩한 정규 43자 Base64URL이다. 본문 16 KiB 한도와 UUID 정규 형식을 검증한다.
- 기존 `sid` 없는 Access Token과 계정에만 연결된 Refresh Token은 새 세션으로 변환하지 않는다. 전환 시 재로그인을 요구한다. 구형 정상 형식 토큰의 로그아웃은 부재 토큰과 같은 200이며, 새 세션은 종료하지 않는다.
- 로그인 응답을 잃으면 새 세션이 반영됐을 수 있다. 자동 로그인 재시도나 보상 삭제를 하지 않는다. 로그아웃 응답 유실은 같은 Refresh Token으로 재시도할 수 있다.

## 아이디 찾기 (AUTH-009, #60)

- `POST /api/auth/find-login-id`, `Content-Type: application/json`, 본문: `{"email":"guardian@example.com"}`. 로그인·인증번호·IP 전달은 필요하지 않다. 기존 JSON 객체 검사와 16 KiB 본문 제한을 적용한다.
- 이메일은 기존 `Email` 규칙대로 앞뒤 공백을 제거하고 전체 소문자로 정규화한다.
- `account.status = ACTIVE`, `deleted_at IS NULL`이며 비어 있지 않은 비밀번호 해시와 로그인 아이디가 있는 계정에만 메일을 보낸다. `profile_setup_status`는 제외 조건이 아니며 프로필 준비 미완료 계정도 포함한다. 정지·탈퇴·계정 대기 상태와 소셜 전용 계정은 발송하지 않는다.
- 정상 응답은 가입 여부·복구 대상 여부·메일 발송 실패와 관계없이 `202`, `Cache-Control: no-store`, `{"code":202,"data":{"message":"입력한 이메일로 가입된 계정이 있으면 아이디를 보내드립니다."}}`다. 아이디는 응답하지 않고 가입 이메일로만 발송한다. 접수 응답은 메일 전달 성공을 보장하지 않는다.
- 전체 아이디 찾기 요청을 이메일·가입 여부와 무관하게 최근 60초 100회까지 허용한다. 본문 검사보다 먼저 적용하므로 형식 오류·이메일별 제한에 걸린 요청도 전체 한도에 포함한다. 다른 API 요청과 합산하지 않는다.
- 이메일별 요청은 60초 간격·최근 1시간 5회다. 유효한 이메일은 미등록·대상 외 계정·발송 실패에도 동일하게 횟수를 소비한다. 이메일별 한도 초과 요청은 이메일별 횟수를 추가하지 않는다. 정규화 이메일의 SHA-256을 Redis 키에 사용하고 가입 인증과 별도 네임스페이스 `auth:recovery:login-id:`를 쓴다. 전체 키 TTL은 60초, 이메일 키 TTL은 1시간이며 허용 요청 시 갱신한다.
- 오류: 입력·JSON 오류 `400 VALIDATION_FAILED`, 본문 초과 `413 REQUEST_BODY_TOO_LARGE`, 미지원 미디어 타입 `415 UNSUPPORTED_MEDIA_TYPE`, 전체·이메일별 제한 `429 RATE_LIMITED`와 `Retry-After`, DB·Redis 장애 또는 Redis 결과 부재 `503 SERVICE_UNAVAILABLE`. 제한·저장소 장애 시 발송하지 않는다.
- Brevo에 동기로 한 번 요청하며 자동 재시도하지 않는다. 발송 실패는 개인정보 없는 내부 경고를 남기고 동일한 202를 유지한다. 비동기 큐·IP 제한·응답 시간 균일화는 구현하지 않아 응답 시간으로 가입 여부를 추측할 가능성이 남는다. 전체 한도를 소진하면 정상 사용자도 제한될 수 있다.
- 프런트엔드·Gateway 라우팅과 공개 경로 등록은 별도 작업이다.

### 아이디 찾기 응답 명세 정합성 (#60 리뷰 반영)

복구 조회는 비밀번호 해시뿐 아니라 빈 로그인 아이디도 제외한다. OpenAPI의 전용 `LoginIdRecoveryAccepted`는 정수 상수 `code: 202`와 필수 `data`를 정의하고, `LoginIdRecoveryAcceptedData`의 `message`는 필수 문자열이다. 실제 응답 생성과 공용 `SuccessResponse`는 유지한다. 202·429·503은 `application/json`과 `Cache-Control: no-store`를 명시하며, 429는 정수 초 단위 `Retry-After`도 문서화한다.

## 비밀번호 재설정 인증번호 요청 (#62, AUTH-007·AUTH-010)

`POST /api/auth/password-reset/code`는 JSON 문자열 `loginId`·`email`을 받는다. 아이디는 영문·숫자 4~20자이며 대소문자를 구분하지 않는다. 이메일은 기존 Email 규칙으로 정규화한다. 두 값이 같은 활성·미탈퇴 계정과 일치하고 비어 있지 않은 로컬 비밀번호가 있을 때만 이메일로 6자리 인증번호를 발송한다. 프로필 생성 상태는 발송 조건이 아니다. 소셜 전용 계정은 대상에서 제외한다.

일치 여부·발송/코드 저장 실패와 무관하게 HTTP 202, `{"code":202,"data":{"message":"아이디와 이메일이 일치하는 계정이 있으면 인증번호를 보내드립니다."}}`를 반환한다. 동기 발송이므로 응답 시간 차이는 남는다. 메일 전달을 보장하지 않는다. 전체 요청은 본문 파싱 전 최근 1분 100회, 이메일별 요청은 조회 전 60초 간격·최근 1시간 5회로 제한하며 아이디 찾기·가입용 제한과 분리한다.

인증번호는 발송 확인 후 5분간 유효하며 HMAC-SHA256으로 계정 UUID·정규화한 아이디·이메일·재설정 용도에 결합한다. 예약은 60초 뒤 만료된다. 발송 실패는 기존 활성 코드를 보존하며 성공한 재발송만 이전 코드를 교체한다. 잘못된 입력은 400 `VALIDATION_FAILED`, 요청 한도 초과는 429 `RATE_LIMITED`와 초 단위 `Retry-After`, 계정 조회·요청 제한 장애는 503 `SERVICE_UNAVAILABLE`이다. 202·429·503에는 `Cache-Control: no-store`를 적용한다.

## 비밀번호 재설정 인증번호 검증 (#62)

`POST /api/auth/password-reset/verify`는 JSON 문자열 `loginId`·`email`·`code`를 받는다. `code`는 숫자 6자리 문자열이다. 매칭 계정을 다시 조회하고 계정·아이디·이메일·용도가 결합된 HMAC으로 검증한다. 불일치·오입력·만료·이미 사용한 번호는 동일한 400 `INVALID_RESET_CODE`다. 번호 형식 등 입력 오류는 400 `VALIDATION_FAILED`다.

성공하면 코드 소비와 재설정 권한 저장을 Redis Lua 한 번으로 처리하고 HTTP 200 `{"code":200,"data":{"resetToken":"<일회용 토큰>"}}`와 `Cache-Control: no-store`를 반환한다. 토큰은 안전한 난수 32바이트의 Base64url 값이며 Redis에는 SHA-256 해시와 계정 UUID·아이디·이메일만 5분 저장한다. 같은 이메일의 새 검증 성공은 이전 재설정 권한을 폐기한다. 응답 유실 시 인증번호를 다시 요청해야 한다.

전체 검증 요청은 본문 파싱 전 최근 1분 600회로 제한한다. 코드별 5회 실패 시 폐기하며 이메일별 최근 1시간 실패 10회 이후에는 429 `RATE_LIMITED`와 `Retry-After`를 반환한다. 재발송해도 이메일별 실패 누적은 유지한다. 계정 조회·Redis 장애는 503 `SERVICE_UNAVAILABLE`다.

## 비밀번호 재설정 완료 (#62)

`POST /api/auth/password-reset/confirm`는 JSON 문자열 `resetToken`·`password`·`passwordConfirm`을 받는다. 대상은 토큰으로만 결정하며 요청의 계정 ID는 사용하지 않는다. 토큰은 발급된 그대로의 43자 Base64url이어야 한다. 비밀번호·확인 값은 NFC 정규화 후 같아야 한다. 8~64 Unicode 코드 포인트, 제어 문자·단독 surrogate·공백만 있는 값 금지, 아이디와 대소문자 구분 없이 같은 값 금지 정책을 적용한다.

비밀번호 입력 오류는 400 `INVALID_PASSWORD`이며 유효한 토큰을 보존한다. 필드 누락·형식 오류는 400 `VALIDATION_FAILED`, 토큰 부재·만료·재사용·인증 후 계정 상태/아이디/이메일 변경은 400 `INVALID_RESET_TOKEN`이다. 유효한 요청은 토큰·미사용 코드·발송 예약을 원자적으로 소비한 뒤 해싱한다. 같은 토큰의 동시 변경은 한 요청만 처리한다. 소비 이후 해싱·DB·세션 저장소 장애에는 503 `SERVICE_UNAVAILABLE`이며 이메일 재인증이 필요하다.

계정과 자격 증명을 잠가 활성·미탈퇴·아이디·이메일·로컬 비밀번호를 재확인한다. 기존 세션을 종료한 뒤 새 Argon2id 해시를 MySQL에 커밋한다. 세션 종료 실패는 비밀번호 변경을 롤백한다. DB 커밋 실패 시 기존 비밀번호를 유지하지만 이미 종료한 세션은 복구하지 않는다. 로그인은 재해시 커밋 이후 계정·자격 증명을 다시 잠가 현재 해시를 확인하고, 같은 잠금을 유지한 채 Redis 세션을 교체한다. 재설정과 새 비밀번호 로그인이 완료된 뒤 재개한 이전 요청은 정상 세션을 대체하기 전에 거부된다.

성공 응답은 HTTP 200 `{"code":200,"data":{"message":"비밀번호가 재설정되었습니다. 다시 로그인해 주세요."}}`이며 자동 로그인하지 않는다. 전체 변경 요청은 파싱 전 최근 1분 600회로 제한하고 초과 시 429 `RATE_LIMITED`·`Retry-After`를 반환한다. 성공·처리 오류에는 `Cache-Control: no-store`를 적용한다. JWT 비활성으로 세션 저장소가 없는 모드에서는 503으로 변경을 거부한다.

## 소셜 로그인 (#78, AUTH-008)

POST /api/auth/social/login (Gateway 외부 경로 /auth-service/api/auth/social/login)

프론트의 next-auth가 카카오·구글 OAuth를 처리한 뒤 BFF(서버)가 호출한다. 일반 로그인과 같이 BFF를 인증한 Gateway 경로에서만 호출하며 JWT 비활성 모드는 404다. 모든 응답은 Cache-Control: no-store다.

| 필드 | 필수 | 설명 |
| --- | --- | --- |
| provider | 예 | next-auth provider id. `kakao` 또는 `google` |
| providerAccessToken | 예 | next-auth `account.access_token`. 공백 없는 ASCII, 4096자 이하 |
| providerAccountId | 아니요 | next-auth `account.providerAccountId`. 보내면 공급자가 확인한 ID와 같아야 한다 |
| name | 아니요 | 신규 계정 이름. 비어 있거나 100자를 넘으면 무작위 닉네임을 쓴다 |

다른 필드(`email`, `profileImageUrl` 등)는 무시한다. 프론트의 `SocialLinkInput`에 `providerAccessToken`만 추가해 그대로 보낼 수 있다. 이메일은 요청값을 쓰지 않고 공급자가 확인한 값만 쓴다.

~~~json
{"provider":"kakao","providerAccessToken":"<next-auth account.access_token>","providerAccountId":"4321","name":"홍길동"}
~~~

성공 응답은 [로그인](#로그인--post-apiauthlogin)과 같은 `LoginResponse`다. 세션은 일반 로그인과 같이 계정당 하나이며 이전 세션을 교체한다.

| HTTP | errorCode | 의미 |
| --- | --- | --- |
| 200 | 없음 | 로그인 성공. 처음이면 계정을 만들고 로그인한다 |
| 400 | VALIDATION_FAILED | JSON 오류, 지원하지 않는 provider, 토큰 형식 오류 |
| 400 | SOCIAL_EMAIL_REQUIRED | 연결이 없는 신규 가입에서 공급자가 인증된 이메일을 주지 않음. 이미 연결된 계정은 이메일 없이도 로그인한다 |
| 401 | SOCIAL_AUTHENTICATION_FAILED | 공급자가 토큰을 거부, 다른 앱에 발급된 토큰, `providerAccountId` 불일치, 정지·탈퇴 계정 |
| 409 | SOCIAL_EMAIL_ALREADY_REGISTERED | 연결되지 않은 같은 이메일 계정이 있음. 자동 연결하지 않는다 |
| 503 | SERVICE_UNAVAILABLE | 공급자 API·DB·세션 저장소 장애, 공급자 앱 ID 미설정 |

- 계정 판정 순서: `(provider, provider_id)` 연결 → 같은 이메일 계정 있으면 409 → 없으면 `account`·`social_auth`·`user_profile`을 한 트랜잭션에 저장한다.
- 신규 계정은 `login_credential`이 없어 아이디 찾기·비밀번호 재설정 대상이 아니다. 닉네임은 `회원` + 영숫자 8자로 무작위 부여하고 Member에서 바꾼다.
- Member 프로필 생성은 커밋 후 시도한다. 실패해도 로그인은 성공하며 `PENDING` 재시도가 완료한다. 닉네임 충돌이면 새 무작위 닉네임으로 최대 3회 다시 시도한다.

## 회원탈퇴 (#64, AUTH-011)

POST /api/auth/withdrawal (Gateway 외부 경로 /auth-service/api/auth/withdrawal)

Authorization: Bearer <Access JWT>와 Content-Type: application/json을 보낸다. 본문은 password 문자열 하나만 허용한다. 비밀번호가 없는 소셜 계정은 빈 객체 `{}`를 보내며, Access JWT의 `iat`가 10분 이내일 때만 탈퇴한다. 10분이 지났으면 `REAUTHENTICATION_REQUIRED`이며 프론트는 `signIn(provider)`로 다시 로그인한 뒤 재시도한다. 소셜 계정이 password를 보내도 비교하지 않는다. 본문 accountId·신원 헤더로 대상을 선택하지 않으며 JWT의 검증된 sub·sid로 결정한다. JWT 비활성 모드는 404다. 모든 응답은 Cache-Control: no-store다. 본문 크기 상한은 16 KiB, 비밀번호 상한은 UTF-16 512단위이며 공백을 제거하지 않고 NFC 정규화 후 현재 해시와 비교한다.

요청 예시:

~~~json
{"password":"현재 비밀번호"}
~~~

| HTTP | errorCode | 의미 |
| --- | --- | --- |
| 200 | 없음 | Auth 탈퇴·익명화·세션 종료 커밋 완료. 응답은 {"code":200,"data":null} |
| 400 | VALIDATION_FAILED | JSON 오류, password 타입 오류·null, 추가 필드 |
| 401 | AUTHENTICATION_REQUIRED | JWT 누락·중복 헤더·서명/클레임 오류, 비활성 세션, 정지·이미 탈퇴한 계정 |
| 401 | INVALID_PASSWORD | 비밀번호 계정의 비밀번호 누락·불일치·빈 문자열·상한 초과 |
| 401 | REAUTHENTICATION_REQUIRED | 소셜 계정의 로그인 후 10분 경과. 다시 로그인 필요 |
| 413 | REQUEST_BODY_TOO_LARGE | 16 KiB 초과 |
| 415 | UNSUPPORTED_MEDIA_TYPE | application/json이 아닌 본문 |
| 503 | SERVICE_UNAVAILABLE | 계정·세션 저장소 장애 또는 DB 커밋 실패 |

탈퇴는 취소·복구하지 않는다. 로그인과 같은 계정 잠금 안에서 현재 비밀번호와 활성 세션을 재확인하고 기존 세션 전체를 종료한 뒤 익명화를 커밋한다. Redis 실패는 DB를 롤백한다. DB 커밋 실패 시 원본 DB는 보존하지만 이미 종료한 세션은 복구하지 않는다. 중복·동시 요청 중 최초 요청만 성공하며 후속 요청은 401이다. 성공 응답 유실 후 재요청도 401이므로 클라이언트는 이를 실패한 탈퇴의 증거로 해석하지 않는다.

200은 Auth 완료만 의미한다. Member 정리 대기 상태는 같은 트랜잭션에 저장하며 Member의 204를 확인할 때까지 재시도한다. Member가 없거나 202·404·5xx·시간 초과이면 대기 상태를 유지한다. Member 비노출·관계 정리 완료를 Auth 200으로 판단하지 않는다.

### Member 정리 내부 계약 제안 (Member #27 구현 전)

Auth는 설정된 Gateway origin에 DELETE /member-service/api/internal/profiles/{계정 UUID}를 전송한다. 기존 전용 X-Auth-Service-Key와 HTTPS·명시적으로 허용한 내부 HTTP 설정, 1초 연결·2초 읽기 제한을 재사용한다. 리다이렉트를 따르지 않는다. 요청 본문은 없다.

Member는 신뢰된 Auth만 허용하고 UUID 단위 정리·비노출·개인정보 제거·양방향 관계 정리를 커밋한 뒤 204를 반환해야 한다. 이미 정리되었거나 원래 프로필이 없는 계정도 탈퇴 tombstone을 유지한 뒤 204를 반환해야 한다. 이후 같은 UUID로 프로필 생성·수정·관계 생성이 불가능해야 하며, 중복 요청·응답 유실·다중 Auth 인스턴스에도 같은 결과를 보장해야 한다. 202는 접수만 뜻하며 완료 확인으로 사용하지 않는다. 404도 완료로 간주하지 않는다. 새 UUID 재가입에는 영향을 주지 않는다.

이 경로·204 의미·인증·tombstone 계약은 Auth 측 구현과 테스트에 반영한 제안이다. 실제 Member #27 및 Gateway의 내부 경로·인증 연동을 완료하기 전에는 end-to-end 완료를 선언하지 않는다.

## 본인 계정 조회 (#82)

GET /api/auth/accounts/me (Gateway 외부 경로 /auth-service/api/auth/accounts/me)

`Authorization: Bearer <Access JWT>` 하나만 보낸다. 요청 본문·경로·쿼리로 계정을 지정하지 않으며 검증된 JWT의 `sub`·`sid`로만 대상을 결정한다. 따라서 다른 계정의 정보는 조회할 수 없다. JWT 비활성 모드에서는 404다. 모든 응답은 `Cache-Control: no-store`다.

성공 응답 예시:

~~~json
{
  "code": 200,
  "data": {
    "accountId": "3f2b8c1e-7d4a-4e9b-9a51-2c6f0e8d1b7a",
    "loginId": "caregiver01",
    "name": "홍길동",
    "phoneNumber": "01012345678",
    "email": "caregiver@example.com",
    "address": "서울특별시 중구 세종대로 110",
    "gender": "FEMALE",
    "birthDate": "1980-05-17"
  }
}
~~~

`data`의 8개 필드는 항상 포함한다. 값은 마스킹하지 않고 저장된 원본을 그대로 응답한다. 소셜 계정의 `loginId`·`gender`·`birthDate`와 아직 등록하지 않은 `phoneNumber`·`address`는 `null`이다. `gender`는 `MALE`·`FEMALE`·`UNKNOWN`, `birthDate`는 `YYYY-MM-DD`다. 비밀번호 해시·소셜 공급자 ID·계정 상태는 응답하지 않는다. 프론트엔드의 `프로필 공개` 항목은 이번 범위에서 제외한다.

| HTTP | errorCode | 의미 |
| --- | --- | --- |
| 200 | 없음 | 본인 계정 정보 |
| 401 | AUTHENTICATION_REQUIRED | Authorization 누락·중복·Bearer 아님, JWT 서명·클레임 오류, 비활성 세션(로그아웃·교체·만료), 정지·탈퇴 계정 |
| 503 | SERVICE_UNAVAILABLE | Redis 세션 저장소 또는 계정 DB 장애 |
| 500 | INTERNAL_SERVER_ERROR | 예상하지 못한 오류 |

401의 세부 원인은 구분하지 않는다. 클라이언트는 401이면 다시 로그인한다.

## 본인 계정 수정 (#85)

`PATCH /api/auth/accounts/me` (Gateway 외부 경로 `/auth-service/api/auth/accounts/me`)

`Authorization: Bearer <Access JWT>` 하나와 `Content-Type: application/json`을 보낸다. JWT 비활성 모드는 404다. 본문은 최대 16 KiB의 JSON 객체이며, 아래 필드 중 하나 이상을 보낸다.

| 필드 | 검증·정규화 |
| --- | --- |
| `name` | 가입과 같은 Unicode 앞뒤 공백 제거 후 코드 포인트 2~50자, 내부 공백 불가 |
| `phoneNumber` | `010`으로 시작하는 ASCII 숫자 11자리, 하이픈·공백 불가 |
| `address` | 코드 포인트 1~255자, 공백만 있는 값 불가. 입력값 그대로 저장 |

미전달 필드는 유지한다. 명시적 `null`, 빈 문자열, 빈 객체, 문자열이 아닌 값과 미허용 필드는 요청 전체를 거부한다. 연락처·주소 삭제는 허용하지 않는다. 소셜 계정도 미등록 연락처·주소를 입력할 수 있다. 이메일·닉네임·아이디·성별·생년월일·프로필 공개 설정은 변경하지 않는다.

~~~json
{
  "name": "김길동",
  "phoneNumber": "01012345678",
  "address": "부산광역시 중구 중앙대로 100"
}
~~~

성공은 `200`과 `{"code":200,"data":<수정된 본인 계정 정보>}`다. `data`는 위 GET과 같은 8개 필드다. MySQL 커밋이 성공한 뒤 응답하며 GET으로 변경 결과를 확인할 수 있다. 모든 처리 응답에 `Cache-Control: no-store`를 적용한다.

| HTTP | errorCode | 의미 |
| --- | --- | --- |
| 400 | VALIDATION_FAILED | JSON·필드 검증 실패, 빈 요청, null·삭제·미허용 필드 |
| 401 | AUTHENTICATION_REQUIRED | 조회와 같은 JWT·활성 세션 검증 실패, 없는·정지·탈퇴 계정 |
| 413 | REQUEST_BODY_TOO_LARGE | 본문 16 KiB 초과 |
| 415 | UNSUPPORTED_MEDIA_TYPE | JSON이 아닌 요청 |
| 503 | SERVICE_UNAVAILABLE | 세션·계정 저장소 장애 또는 트랜잭션 실패 |
| 500 | INTERNAL_SERVER_ERROR | 예상하지 못한 오류 |

입력 오류의 메시지는 `입력한 정보를 다시 확인해 주세요.`, 503은 `일시적으로 계정 정보를 수정할 수 없습니다. 잠시 후 다시 시도해 주세요.`다. 신원은 검증된 JWT에서만 결정한다. 계정 행 잠금 후 상태를 다시 확인하고 전달된 필드만 한 트랜잭션에서 저장한다. 동시 부분 수정은 직렬화하며, 탈퇴가 먼저 커밋되면 수정은 거부하고 익명화된 정보를 복구하지 않는다. 프론트 연동은 별도 작업이다.

## BFF 서버 세션 보관 API (#92)

Auth의 로그인 JWT 기능이 활성화된 경우에만 아래 세 POST 경로를 등록한다. Gateway 외부 접두사는 `/auth-service`이며 실제 BFF 인증·라우팅 적용과 프런트 전환은 별도 작업이다. 이 API를 사용자 Access Token만으로 공개하지 않는다.

모든 요청은 단일 `X-Auth-Internal-Key`가 필요하며 기존 현재·이전 키 교체 계약을 따른다. 모든 응답은 `Cache-Control: no-store`다. JSON 본문만 허용하고 실제 본문 크기는 16 KiB까지다. Swagger 공개 명세에서는 제외한다.

| Auth 내부 경로 | 요청 | 성공 |
| --- | --- | --- |
| `POST /api/auth/bff-sessions` | `accessToken`, `refreshToken`, `user` | 201, `{"code":201,"data":{"sessionId":"<난수 ID>","expiresAt":<Unix 초>}}` |
| `POST /api/auth/bff-sessions/read` | `{"sessionId":"<난수 ID>"}` | 200, 아래 세션 JSON을 `data`에 반환 |
| `POST /api/auth/bff-sessions/delete` | `{"sessionId":"<난수 ID>"}` | 204, 본문 없음. 없는 ID의 반복 삭제도 성공 |

생성의 `user`는 UUID 문자열 `id`, 유효한 이메일 `email`(최대 254자), 문자열 `name`(최대 100자), 문자열 `profileImageUrl`(최대 2048자)이다. 이름과 사진 URL은 빈 문자열을 허용한다. 이메일은 기존 Email 규칙으로 정규화한다. 표시 정보는 인증된 BFF가 Auth 계정 조회 후 전달하는 스냅샷이며 계정 DB를 수정하지 않는다. UUID는 검증된 JWT의 sub와 같아야 한다. Access Token은 최대 8192자의 공백 없는 ASCII 문자열이며 기존 RS256 검증·현재 활성 Auth 세션 검사를 통과해야 한다. Refresh Token은 현재 발급 형식인 32바이트 난수의 43자 정규 Base64URL 문자열이다. Refresh Token 갱신·재사용 검증을 수행하는 API가 아니다.

조회 성공의 data 구조는 기존 Next.js 서버 세션과 같다.

~~~json
{
  "accessToken": "<Auth Access JWT>",
  "refreshToken": "<Auth Refresh Token>",
  "expiresAt": 2000000000,
  "user": {
    "id": "11111111-1111-4111-8111-111111111111",
    "email": "member@example.test",
    "name": "회원",
    "profileImageUrl": ""
  }
}
~~~

ID는 Auth JWT의 sid와 다른 32바이트 난수이며 43자 정규 Base64URL이다. URL·쿼리·로그에 넣지 않는다. 만료는 요청값이 아닌 검증된 JWT의 exp에서 정하며 조회로 연장하지 않는다. 조회 시 서명·만료·사용자 UUID·Auth 세션 활성 상태·저장 만료와 JWT 만료의 일치를 다시 확인한다. 세션 삭제는 BFF 보관 데이터만 삭제하며 Auth 로그아웃은 기존 계약을 유지한다.

| HTTP | errorCode | 의미 |
| --- | --- | --- |
| 400 | VALIDATION_FAILED | JSON·필드·길이·UUID·이메일·정규 ID 형식 오류 |
| 401 | ACCESS_TOKEN_INVALID | 생성 시 JWT 검증 실패·계정 불일치·Auth 세션 비활성·만료 |
| 403 | REQUEST_SOURCE_UNTRUSTED | 호출자 키 누락·중복·불일치 |
| 404 | BFF_SESSION_NOT_FOUND | 조회 대상 부재·만료·교체·폐기 등 유효한 BFF 세션 없음 |
| 413 | REQUEST_BODY_TOO_LARGE | 본문 제한 초과 |
| 415 | UNSUPPORTED_MEDIA_TYPE | JSON이 아닌 본문 |
| 503 | SERVICE_UNAVAILABLE | Auth/BFF Redis 조회·저장·삭제 장애, 저장 확인 불가, 손상된 저장 JSON |

조회 404만 세션 없음으로 처리하며, 503은 기존 쿠키를 삭제하거나 성공으로 바꾸지 않는다. 생성·조회·삭제는 자동 재시도하지 않는다. 타임아웃 뒤 생성 결과를 잃어버린 보관 키는 원래 만료에 따라 사라진다.
