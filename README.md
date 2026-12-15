# 인증 서비스 설계 문서

인증 서비스의 책임, 사용자 동작, 보안 정책과 외부 계약을 정리하는 프로젝트다. 문서의 제안과 미결정 항목은 설계 검토에 사용한다. 프로젝트는 MSA와 헥사고날 아키텍처를 채택한다. 기본 애플리케이션은 Spring Boot 4.1.2의 Web MVC 스타터, JDK 17, Gradle 8.14.3을 사용한다. Java 기본 패키지는 `com.kjh.auth`다. 영속성 설계의 MySQL 버전은 8.4.13으로 고정한다.

작업에 적용되는 공통 규칙은 [프로젝트 작업 지침](AGENTS.md)에서 확인한다. 기능 설계는 요구사항과 보안 정책에서 시작하고, 합의한 동작을 API와 저장소 설계 및 테스트에 연결한다.

## 로컬 실행

JDK 17이 설치된 환경에서 저장소 루트에서 실행한다. Gradle Wrapper는 `gradle-8.14.3-bin.zip`을 사용한다. Gradle 배포 파일과 의존성 캐시가 없으면 최초 실행 시 인터넷 연결이 필요하다. 이메일 인증 실행에는 MySQL·Redis 연결 설정과 Brevo 발송 설정이 필요하며, 아래 MySQL 스키마 준비 조건을 충족해야 한다.

```powershell
.\gradlew.bat bootRun
```

macOS와 Linux에서는 `sh ./gradlew bootRun`을 실행한다. Spring 설정은 `src/main/resources/application.yaml`에 있다. 패키징 명령은 [개발 워크플로](docs/workflow.md#로컬-검증)를 참고한다.

### 발표용 테스트 계정 동시 로그인 (#109)

기본값은 비활성화다. 기존 로그인 설정과 함께 다음 환경변수를 Auth 서버에 설정한다.

```dotenv
AUTH_DEMO_LOGIN_ID=test
AUTH_DEMO_EXPIRES_AT=2026-12-16T08:59:01Z
```

종료 시각은 2026년 12월 16일 17:59:01 KST다. 배포나 재시작 때부터 24시간을 다시 계산하지 않는다.
두 설정은 함께 제공해야 하며, 잘못된 시각이나 존재하지 않거나 비활성인 대상 계정은 시작 시 거부한다.
시작 시 로그인 ID를 활성 계정 UUID로 조회하고 그 계정만 동시 접속을 허용한다. 계정의 비밀번호와 기존 로그인 검증은 그대로 사용한다.
종료 시각부터 체험 세션의 확인·갱신·재응답을 거부하며, 이후 일반 로그인은 기존 단일 세션 정책을 따른다.
개별 로그아웃은 다른 기기에 영향을 주지 않는다. 비밀번호 재설정·탈퇴의 전체 종료는 모든 체험 세션을 무효화한다.
설정 제거는 신규 동시 세션 생성을 끄며, 이미 발급한 세션을 조기 종료하려면 해당 계정의 전체 세션 종료가 필요하다.

QR 자동 로그인은 frontend 이슈 [#84](https://github.com/louie-kury/frontend/issues/84)의 별도 작업이다.
Auth와 frontend의 배포 및 환경변수 설정을 모두 마쳐야 사용할 수 있다. 비밀번호는 프런트엔드 서버의 비밀 설정으로만 전달한다.
같은 테스트 계정을 사용하는 방문자의 데이터와 변경 내용은 공유된다.

### Eureka 등록

서비스 이름은 `auth-service`다. 기본·`local` 프로필에서는 Eureka를 비활성화하며 `docker` 프로필에서만 등록한다. Spring Boot BOM은 4.1.2로 강제해 전이 의존성에 의해 실행 버전이 바뀌지 않도록 하고 Spring Cloud 2025.1.4를 사용한다.

| 환경 변수 | Docker 배포 설정 |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | `docker` |
| `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE` | 필수. 예: `http://eureka:8761/eureka/` |
| `EUREKA_INSTANCE_HOSTNAME` | Gateway가 접근할 호스트 이름. 기본값 `auth-service` |
| `SERVER_PORT` | Auth 수신·등록 포트. 기본값 `8080` |

기존 Compose의 환경 변수를 그대로 사용한다. Auth는 호스트 이름으로 등록하며 서비스 목록은 가져오지 않는다. 배포 후 Eureka의 새 인스턴스가 `UP`이고 등록 주소가 Gateway에서 접근 가능한지 확인한다. Gateway의 `/auth-service/api/docs`와 통합 Swagger 검증은 [#30](https://github.com/louie-kury/KJH-auth-service/issues/30)에서 추적한다. 이 설정은 로그인·JWT 기능을 활성화하지 않는다.

### 보호자 가입 이메일 인증

저장소 루트의 `.env`를 Spring Config Data로 읽는다. MySQL은 `MYSQL_URL`(JDBC 형식), `MYSQL_USERNAME`, `MYSQL_PASSWORD`, Redis는 `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD`를 사용한다. 이메일 인증 API는 기본 실행에서 활성화된다.

```powershell
.\gradlew.bat bootRun
```

발신 주소는 `BREVO_SENDER_EMAIL`, 인증번호 HMAC 키는 `VERIFICATION_CODE_HMAC_KEY`로 매핑한다. Brevo HTTP API 인증에는 `BREVO_API_KEY`를 사용한다.

AUTH-006을 로컬 또는 배포 환경에서 사용하려면 MySQL 8.4.13, Redis 8.2.11과 Brevo HTTP API 키를 준비한다. 인증번호와 가입 증명값은 Redis에 저장하지만, 기존·탈퇴 계정의 이메일 차단을 위해 MySQL의 `svc_identity.account`를 조회한다. MySQL 접근에는 Spring Data JPA를 사용한다. 애플리케이션 시작 시 `ddl-auto=validate`로 전체 엔티티를 검증하므로 이메일 인증만 사용하더라도 `account`, `login_credential`, `user_profile` 세 테이블을 모두 준비해야 한다. 이메일 조회에는 애플리케이션 계정의 `SELECT` 권한이 필요하며 가입·로그인에는 해당 저장·갱신 권한도 필요하다. Hibernate는 스키마를 자동 변경하지 않으며 Flyway는 기본 비활성화 상태를 유지한다.

스키마는 [V1](src/main/resources/db/migration/V1__create_signup_tables.sql), [V2](src/main/resources/db/migration/V2__make_account_email_case_insensitive.sql) 순서로 준비한다. 적용 전 최종 컬럼·인덱스와 기존 데이터는 [마이그레이션 안내](docs/database.md#이메일-비교-기준-마이그레이션)에 따라 확인한다. 별도 초기화 SQL을 사용했다면 최종 정의와 동등한지 확인한다. 상태 코드와 호출 조건은 [이메일 인증 계약](docs/api.md#보호자-가입-이메일-인증-auth-006)을 참고한다.

| 환경 변수 | 값 |
| --- | --- |
| `AUTH_SIGNUP_EMAIL_FROM` | Brevo에 등록한 발신 이메일 주소 |
| `AUTH_SIGNUP_EMAIL_HMAC_KEY` | 무작위 32바이트 이상의 키를 Base64로 인코딩한 값 |
| `AUTH_SIGNUP_EMAIL_GLOBAL_SEND_LIMIT_PER_MINUTE` | 서비스 전체 분당 발송 한도. 기본값 `100`이며 운영 Brevo 할당량을 기준으로 조정 |
| `AUTH_SIGNUP_EMAIL_GLOBAL_VERIFICATION_LIMIT_PER_MINUTE` | 서비스 전체 최근 1분 검증 요청 한도. 기본 `600`, 양수만 허용. IP·이메일과 무관하며 본문 검사·MySQL 조회 전에 적용 |
| `SPRING_DATA_REDIS_HOST`, `SPRING_DATA_REDIS_PORT` | 여러 키를 한 스크립트에서 처리할 수 있는 단일 Redis 쓰기 주 노드의 접속 정보 |
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | MySQL JDBC URL과 인증 정보 |
| `BREVO_API_KEY` | Brevo 트랜잭션 메일 API 키 |

Brevo HTTP API는 HTTPS로 연결한다. 운영 발송 전에 발신 주소를 등록하고 발신 도메인의 Brevo 코드·DKIM·DMARC를 설정한다. API 키와 HMAC 키는 배포 환경의 비밀 설정으로 주입한다. [Brevo HTTP API 가이드](https://developers.brevo.com/reference/send-transac-email) · [Brevo 도메인 인증 가이드](https://help.brevo.com/hc/en-us/articles/12163873383186-Authenticate-your-domain-with-Brevo-Brevo-code-DKIM-DMARC)

가입 증명값의 유효기간, 동시 요청과 오류 후 재시도는 [가입 API 계약](docs/api.md#저장과-재시도)을 따른다.

### 로그인 (AUTH-001)

로그인과 JWKS 조회는 기본 실행에서 비활성화돼 있다. 사용하려면 `svc_identity`에 V1부터 최신 V 파일까지 [직접 적용](docs/database.md#스키마-적용)하고 MySQL·Redis 연결을 구성한다. 배포 환경에서 `AUTH_LOGIN_JWT_ENABLED=true`와 JWT 발급자·대상, 서명 키 내용을 설정한다. 개인키 PEM과 공개 JWKS는 비밀 저장소에서 환경변수 내용으로 주입한다. 로그인 출처·IP 처리와 Gateway 경유 조건은 [호출 계약](docs/api.md#로그인-ip-전달), JWT 설정은 [로그인 설정](docs/security.md#로그인-jwt-설정과-키-교체)을 따른다.

### 로그인·JWKS 배포 준비 (#35)

배포별 issuer·audience·active kid와 각 Environment의 키 내용을 먼저 확정한다. `JWT_SECRET`은 이 RS256 발급 설정을 대신하지 않는다. Auth는 PEM·JWKS 환경변수 내용만 읽으며 키 파일 경로와 마운트를 사용하지 않는다.

1. [배포 입력과 키 주입](docs/security.md#로그인jwks-배포-준비-35)에 따라 키 내용을 환경별 Secrets에 등록하고 컨테이너에 전달한다.
2. MySQL의 기존 V1·V2 적용 상태와 Redis 연결을 확인한 뒤 로그인 환경 변수를 설정하고 Auth를 재생성한다. 이 작업을 위해 배포 DB에서 통합 테스트나 자동 마이그레이션을 실행하지 않는다.
3. [Gateway 인계 계약](docs/api.md#gateway-로그인jwks-인계-35)과 실제 호출 경로를 대조한다.
4. [검증과 결과 기록](docs/testing.md#로그인jwks-배포-검증-35)에 따라 로컬 테스트와 실제 배포 확인을 구분한다. 배포 확인 전에는 #35 완료로 판단하지 않는다.

#### 개발 서버 PC 적용

개발 배포는 `dev` 브랜치와 Environment `dev`, 운영 배포는 `main` 브랜치와 Environment `prod`를 사용합니다. 이 저장소의 `deploy/service.yml`과 배포 워크플로가 Environment Secrets를 컨테이너 환경변수로 전달합니다. 기존 외부 공통 Compose를 사용하는 경우에는 해당 Auth 블록도 별도로 맞춰야 합니다.

**키 준비:** 개발 Environment `dev`는 기존 `AUTH_DEV_JWT_PRIVATE_KEY_PEM`·`AUTH_DEV_JWT_PUBLIC_JWKS` Secrets를 사용합니다. 개발 워크플로가 아래 공통 컨테이너 입력 이름으로 매핑합니다. 운영 Environment `prod`는 아래 공통 이름으로 별도 운영 키 내용을 등록합니다. EC2 SSH 접속 키와 JWT 서명 키는 분리합니다. 개발·운영에서 같은 키를 사용하지 않습니다.

| Environment Secret | 값 |
| --- | --- |
| `AUTH_LOGIN_JWT_PRIVATE_KEY_PEM` | PKCS#8 RSA 개인키 PEM 전체. 실제 줄바꿈을 포함합니다. |
| `AUTH_LOGIN_JWT_PUBLIC_JWKS` | 같은 개인키에 대응하는 공개키를 포함한 JWKS JSON 전체 |

개발 Secret 이름을 바꾸거나 새 키를 생성할 필요는 없습니다. 로컬 실행은 `.env` 또는 실행 환경변수에 공통 이름 `AUTH_LOGIN_JWT_PRIVATE_KEY_PEM`·`AUTH_LOGIN_JWT_PUBLIC_JWKS`로 키 내용을 전달합니다. Secret은 다시 읽을 수 없으므로 원본 파일을 별도의 접근 제한된 암호화 저장소에 백업합니다. 백업 파일은 Auth의 실행 입력으로 사용하지 않습니다.

키가 없다면 등록 담당자의 Windows PC에서 Git Bash로 아래 명령을 한 번 실행합니다. 키 내용은 로그·이슈·커밋에 남기지 않으며 배포마다 재생성하지 않습니다.

```bash
(
set -euo pipefail
umask 077
key_dir="$HOME/auth-dev-jwt"
kid="auth-dev-01"

if [[ -e "$key_dir/private.pem" || -e "$key_dir/jwks.json" ]]; then
  echo "기존 키가 있습니다. 덮어쓰지 않고 중단합니다." >&2
  exit 1
fi

mkdir -p "$key_dir"
identity="$(/c/Windows/System32/whoami.exe | tr -d '\r')"
MSYS_NO_PATHCONV=1 icacls.exe "$(cygpath -w "$key_dir")" /inheritance:r /grant:r "${identity}:(OI)(CI)F" '*S-1-5-18:(OI)(CI)F' >/dev/null

openssl genpkey -algorithm RSA \
  -pkeyopt rsa_keygen_bits:3072 \
  -pkeyopt rsa_keygen_pubexp:65537 \
  -out "$key_dir/private.pem"

hex="$(openssl rsa -in "$key_dir/private.pem" -noout -modulus)"
hex="${hex#Modulus=}"
hex="${hex//$'\r'/}"
[[ ${#hex} -eq 768 && "$hex" =~ ^[0-9A-Fa-f]+$ ]] || { echo "공개키 추출 실패" >&2; exit 1; }

n="$(
  for ((i=0; i<${#hex}; i+=2)); do
    printf '%b' "\\x${hex:i:2}"
  done | openssl base64 -A | tr '+/' '-_' | tr -d '='
)"
printf '{"keys":[{"kty":"RSA","use":"sig","alg":"RS256","kid":"%s","n":"%s","e":"AQAB"}]}\n' \
  "$kid" "$n" > "$key_dir/jwks.json"

openssl pkey -in "$key_dir/private.pem" -check -noout
echo "Secret 등록용 파일 위치: $(cygpath -w "$key_dir")"
)
```

**Compose 입력:** JWT 키 파일 준비 단계, 키 볼륨 마운트와 `AUTH_KEYS_DIR`·`AUTH_LOGIN_JWT_*_FILE`을 제거하고 아래 환경변수를 전달합니다. 로그인 활성화 여부·issuer·audience·active kid도 함께 전달합니다.

```yaml
      AUTH_LOGIN_JWT_PRIVATE_KEY_PEM: "${AUTH_LOGIN_JWT_PRIVATE_KEY_PEM:-}"
      AUTH_LOGIN_JWT_PUBLIC_JWKS: "${AUTH_LOGIN_JWT_PUBLIC_JWKS:-}"
```

PEM은 실제 줄바꿈을 포함한 원문을 전달합니다. 문자열 `\n`으로 치환하거나 Base64를 한 번 더 적용하지 않습니다. 로컬 Compose의 `.env`에서는 전체 PEM을 작은따옴표로 감싼 여러 줄 값으로 작성할 수 있습니다. 앱을 직접 실행하면 Spring의 properties 형식 `.env`와 호환되도록 PEM 줄바꿈을 `\n` escape로 작성하거나 실제 환경변수로 전달합니다. 실제 비밀값은 커밋하지 않습니다.

**활성화와 교체:** issuer·audience는 Gateway의 검증 설정과, active kid는 JWKS의 키 ID와 맞춥니다. `AUTH_LOGIN_JWT_ENABLED=true`로 설정하고 키와 DB·Redis 연결을 확인한 뒤 Auth를 재생성합니다. 키 내용은 시작 시 읽으므로 Secrets 변경만으로 실행 중인 Auth에 반영되지 않습니다. 일반 교체 시에는 새 공개키와 이전 공개키를 JWKS에 함께 보존하고 새 kid로 서명한 뒤 기존 토큰 만료·Gateway 캐시 정책에 따라 이전 키를 제거합니다. 개인키와 JWKS를 일관된 한 쌍으로 복원할 수 있도록 백업합니다.

컨테이너 환경변수에는 개인키가 포함됩니다. Docker 관리 권한을 제한하고 전체 `docker inspect`, `docker compose config`, 환경변수·키·로그인 응답을 로그에 출력하지 않습니다. Compose 확인은 `docker compose config --quiet`로 수행합니다. 실제 배포·Gateway 검증은 로컬 빌드와 별도로 기록합니다.

### Swagger UI와 OpenAPI

Swagger UI와 OpenAPI JSON은 모든 프로필에서 활성화된다. Auth의 문서 경로는 `/api/docs`이며 Gateway에서는 `/auth-service/api/docs`로 명세를 조회한다. 로컬에서 확인하려면 위의 MySQL·Redis·이메일 인증 실행 설정을 준비하고 다음과 같이 실행한다.

```powershell
.\gradlew.bat bootRun
```

Git Bash, macOS와 Linux에서는 `sh ./gradlew bootRun`을 실행한다. 기본 포트 기준 Swagger UI는 `http://localhost:8080/swagger-ui/index.html`, OpenAPI JSON은 `http://localhost:8080/api/docs`에서 확인한다.

로컬 문서에는 `/api/auth/**` API와 `/.well-known/jwks.json` 조회를 포함한다. `docker` 프로필에서는 Gateway가 라우팅하는 `/api/auth/**` 명세만 제공하고 내부 조회용 JWKS 작업은 제외한다. JWT 기능이 활성화되면 JWKS 실제 엔드포인트는 유지한다. 로컬에서는 로그인과 JWKS 명세를 항상 표시하지만 실제 호출은 `AUTH_LOGIN_JWT_ENABLED=true`와 로그인 실행 설정이 필요하다. Swagger UI의 요청 실행은 실제 API를 호출하므로 발송·가입 같은 작업도 실제로 수행된다. 운영에서는 `local` 프로필을 활성화하지 않는다.

## 문서 안내

작업마다 읽을 문서는 [작업별 문서](AGENTS.md#작업별-문서)에서 찾는다.

| 문서 | 내용 |
| --- | --- |
| [AGENTS.md](AGENTS.md) | 프로젝트 목적, 기술 스택, 실행 안내 위치 |
| [아키텍처](docs/architecture.md) | 실제 구조, 책임, 의존성과 상태 변경 경계 |
| [코드 컨벤션](docs/conventions.md) | 네이밍, 포매터, 테스트 |
| [Git 및 GitHub 규칙](docs/git.md) | 브랜치, 커밋, 이슈, PR |
| [요구사항](docs/requirements.md) | 요구사항 ID, 관찰 가능한 동작, 계약과 오류 조건 |
| [보안](docs/security.md) | 인증·인가, 민감 데이터, 운영 설정의 출처 |
| [워크플로](docs/workflow.md) | 계획 위치, 승인 절차, 검증 명령 |
| [데이터베이스](docs/database.md) | 스키마, 무결성, 마이그레이션, 복구 |
| [API 계약](docs/api.md) | 인터페이스, 오류 응답, 호출자 호환성 |
| [테스트](docs/testing.md) | 검증 범위, 실행 명령, 환경과 데이터 |

### Member 가입 연동 (#40)

새 Auth 실행 전에 V1·V2 이후 [V3](src/main/resources/db/migration/V3__add_member_profile_setup.sql)를 적용한다. 기존 스키마에 Hibernate가 컬럼을 자동 추가하지 않는다. 가입 쓰기 중지, 기존 계정 처리와 롤백 제약은 [V3 적용 순서](docs/database.md#member-프로필-준비-상태와-v3-적용-40)를 따른다.

| 환경 변수 | 의미 |
| --- | --- |
| `AUTH_MEMBER_GATEWAY_URL` | Gateway origin. 기본 HTTPS, 로컬 루프백 HTTP 허용 |
| `AUTH_MEMBER_ALLOW_INTERNAL_HTTP` | 기본 `false`. `true`이면 위에 지정한 Docker 내부 Gateway origin의 HTTP 허용 |
| `AUTH_MEMBER_SERVICE_KEY` | Gateway의 `GATEWAY_AUTH_SERVICE_KEY`와 일치하는 전용 키. 다른 자격·서명 키와 분리 |
| `AUTH_MEMBER_RETRY_ENABLED` | 기본 `true`. 대기 프로필 자동 재시도 |
| `AUTH_MEMBER_RETRY_DELAY_MS` | 기본 `15000`. 최대 100계정씩 ID 순회 |

미설정 시 프로필 준비는 대기하고 닉네임 조회는 503이다. 가입 응답 201·202·409, 충돌 후 이메일 증명 없는 재개와 로그인 완료 조건은 [API 계약](docs/api.md#저장과-재시도)을 따른다. 기존 계정은 Member로 이관하지 않는다. 실제 키·토큰은 문서·로그에 기록하지 않는다. 이번 변경은 Compose·Nginx·배포 워크플로를 바꾸지 않는다.

### Docker 내부 Gateway HTTP와 이메일 IP 정책 (#44)

내 PC와 배포 서버 모두 이메일 인증번호 발송·검증·증명 폐기는 IP 헤더와 직접 연결 IP를 사용하지 않는다. 이메일별·전체 발송 제한과 코드 검증 실패 제한은 유지한다. 기존 `AUTH_SIGNUP_EMAIL_TRUSTED_GATEWAY` 설정은 제거했으며 더 이상 사용하지 않는다. 상세 계약은 [이메일 인증](docs/api.md#보호자-가입-이메일-인증-auth-006)을 따른다.

배포 서버에서 Auth와 Gateway가 격리된 같은 Docker 네트워크에 있을 때만 `AUTH_MEMBER_ALLOW_INTERNAL_HTTP=true`를 설정한다. `AUTH_MEMBER_GATEWAY_URL`에는 실제 서비스명과 수신 포트를 확인한 origin 하나를 지정한다. `http://gateway:8080`은 확인할 후보이며 확정 주소가 아니다. 경로·userinfo·query·fragment와 redirect는 허용하지 않는다. 사설 IP 대역 전체를 신뢰하지 않는다.

HTTP 구간의 서비스 키는 암호화되지 않는다. 외부 접근 차단과 Docker 네트워크 격리를 확인하고, `AUTH_MEMBER_SERVICE_KEY`를 Gateway의 `GATEWAY_AUTH_SERVICE_KEY`와 일치시킨다. 내부 JWT 서명 키와는 별개다. 주소·키 주입과 실제 닉네임 조회·초기 프로필 생성은 배포 서버에서 별도 검증한다. BFF 로그인과 gateway #32 전체 완료를 뜻하지 않는다.

### 아이디 찾기 (AUTH-009, #60)

`POST /api/auth/find-login-id`에 `{"email":"guardian@example.com"}`을 보낸다. 대상 계정의 로그인 아이디는 가입 이메일로 발송하며 화면에는 가입 여부와 관계없이 같은 안내를 표시한다. 전체 아이디 찾기 요청은 최근 1분 100회, 이메일별 요청은 60초 간격·최근 1시간 5회다. 기존 `BREVO_SENDER_EMAIL`·`BREVO_API_KEY`와 MySQL·Redis 설정을 사용한다. 새 환경변수나 스키마는 필요하지 않다. 발송은 동기 1회이며 202 응답은 메일 도착을 보장하지 않는다. Gateway 공개 경로·프런트엔드 연동은 별도 작업이다. 상세 계약과 한계는 [API 계약](docs/api.md#아이디-찾기-auth-009-60)을 따른다.

외부 서비스 없이 핵심 흐름을 확인하려면 `.\gradlew.bat test --tests com.kjh.auth.recovery.* --tests com.kjh.auth.account.adapter.out.mysql.MysqlRecoveryAccountLookupTest`를 실행한다.

아이디 찾기의 실제 MySQL·Redis 통합 검사는 `AUTH_RECOVERY_TEST_MYSQL_URL`·`AUTH_RECOVERY_TEST_MYSQL_USER`·`AUTH_RECOVERY_TEST_MYSQL_PASSWORD`·`AUTH_RECOVERY_TEST_REDIS_URI`를 지정해 실행한다. 로컬 전용 MySQL `auth_recovery_test` DB와 Redis DB 15만 허용한다. 일회용 컨테이너 준비·실행·정리는 [실제 저장소 검사](docs/testing.md#아이디-찾기-실제-저장소-회귀-검사-60-리뷰-반영)를 따른다.

### 비밀번호 재설정 (AUTH-007·AUTH-010, #62)

1. `POST /api/auth/password-reset/code`: 아이디·가입 이메일이 일치하면 5분 유효한 인증번호를 발송한다.
2. `POST /api/auth/password-reset/verify`: 아이디·이메일·인증번호를 검증하고 5분짜리 일회용 `resetToken`을 발급한다.
3. `POST /api/auth/password-reset/confirm`: `resetToken`·`password`·`passwordConfirm`으로 비밀번호를 바꾸고 기존 Auth 세션을 모두 종료한다.

기존 Brevo·HMAC·MySQL·Redis 설정을 사용하며 새 의존성·스키마는 없다. 세션 종료 수단이 없는 JWT 비활성 모드에서는 변경을 거부한다. 입력 오류는 토큰을 보존하지만 토큰 소비 후 장애는 이메일 재인증이 필요하다. 상세 입력·제한·오류와 실패 경계는 [API 계약](docs/api.md#비밀번호-재설정-완료-62)을 따른다. 실제 Brevo 전달·Gateway 세션 확인·프런트엔드 연동은 별도 검증이다.
