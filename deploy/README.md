# auth-service 배포 가이드

로그인과 회원 인증을 처리합니다. JWT 개인키 PEM과 공개 JWKS는 환경별 Secrets에서 컨테이너 환경변수 내용으로 전달합니다. 배포 PC의 키 파일과 볼륨 마운트는 사용하지 않습니다.

공통 절차는 [서비스별 배포 가이드](https://github.com/louie-kury/louie-kury-document/blob/dev/docs/deploy/서비스별-배포-가이드.md)에 있습니다.

## 이 서비스

| 항목 | 값 |
| --- | --- |
| 저장소 | `KJH-auth-service` |
| Compose 서비스 이름 | `auth-service` |
| 컨테이너 이름 | `auth-service` |
| 이미지 | `DOCKER_USERNAME/auth` 또는 변수 `IMAGE_REPOSITORY` |
| 포트 | 호스트 포트 없음 |
| 개발 배포 | `dev` 브랜치 push, Environment `dev` |
| 운영 배포 | `main` 브랜치 push, Environment `prod` |

## 로그아웃 배포 전 확인 (#97)

개발·운영 배포는 각 GitHub Environment(`dev`·`prod`)의 변수 `AUTH_LOGOUT_BOUNDARY_VERIFIED`가 정확히 `true`일 때만 허용합니다. 미설정·빈 값·다른 값은 Docker Compose 실행이나 운영 SSH 연결 전에 실패합니다. 자동 배포와 수동 실행 모두 같은 검사를 거칩니다. JWT 기능 비활성화 여부와 관계없이 확인이 필요하며, 빌드·테스트·이미지 게시 자체는 유지합니다.

변수를 설정하기 전에 대상 환경에서 다음 근거를 PR 또는 배포 기록에 남깁니다.

- Gateway #78/#79가 실제 배포됐으며, 로그아웃의 BFF 키·실제 허용 피어 검증이 적용됐는지 확인합니다.
- Auth의 직접 접근이 차단됐는지 확인합니다. 호스트 포트 비공개뿐 아니라 공유 Docker 네트워크의 다른 컨테이너, 우회 프록시와 방화벽 경로를 확인합니다.
- 확인 대상 환경·배포 커밋·확인 시각·수행자와 허용·거부 결과를 기록합니다. 비밀키·토큰은 기록하지 않습니다.

근거가 없거나 조건을 충족하지 못하면 변수를 설정하지 않고 배포를 보류합니다. 저장소 공통 변수로 일괄 허용하지 않으며 환경별로 확인합니다. Gateway·프록시·네트워크 구성이 바뀌면 해당 환경의 변수를 제거하고 재확인합니다. 이 변수는 실제 접근 제어를 대신하지 않는 운영 확인 절차입니다. 현재 실제 환경의 검증은 완료하지 않았으며 이 변경에서 변수도 설정하지 않습니다.

## 설정을 바꾸는 방법

`deploy/service.yml` 에 컨테이너로 넣을 키를 적습니다. 값 자리는 `${변수이름}` 입니다. 배포할 때 GitHub Actions Environment `dev` 또는 `prod` 의 같은 이름 변수나 secret 이 그 자리에 들어갑니다. 비밀번호는 secret 으로 둡니다.

로컬 테스트는 저장소 루트의 `.env` 를 사용합니다. `.env.example` 을 `.env` 로 복사한 뒤 값을 채우고, 저장소 루트에서 다음을 실행합니다.

```bash
docker compose --env-file .env -f deploy/service.yml up
```

`.env` 는 커밋하지 않습니다. yml 에 `:-기본값` 이 있는 키는 `.env` 와 Actions 변수가 모두 없으면 그 기본값을 씁니다. `:?` 인 키는 값이 없으면 배포가 멈춥니다.

DB는 `MYSQL_URL`·`MYSQL_USERNAME`·`MYSQL_PASSWORD`, Redis는 `REDIS_HOST`·`REDIS_PORT`·`REDIS_PASSWORD`로 연결합니다. `DATA_SERVER_HOST`·`REMOTE_DB_*`·`JWT_SECRET`·`INTERNAL_AUTH_SECRET`은 Auth 배포 입력에서 제거했습니다. `AUTH_GATEWAY_SHARED_SECRET`·DB/Redis 비밀번호·메일 API 키·인증코드 HMAC 키는 Secrets로, 주소·불리언·숫자 정책은 Variables로 등록합니다.

Gateway 호출은 `GATEWAY_URL`·`ALLOW_HTTP`·`AUTH_GATEWAY_SHARED_SECRET`을 전달합니다. `ALLOW_HTTP=true`는 HTTP와 HTTPS를 모두 허용하며 실제 프로토콜은 URL이 결정합니다. HTTP는 격리된 내부 네트워크에서만 사용합니다. `MEMBER_PROFILE_CREATION_RETRY_ENABLED`·`MEMBER_PROFILE_CREATION_RETRY_DELAY_MS`와 `AUTH_SIGNUP_EMAIL_CODE_SEND_GLOBAL_LIMIT_PER_MINUTE`·`AUTH_SIGNUP_EMAIL_CODE_VERIFICATION_GLOBAL_LIMIT_PER_MINUTE`도 워크플로와 Compose에서 같은 이름으로 전달합니다.

다른 팀 Compose에서 새 선택값을 전달하지 않아도 앱 기본값을 사용합니다. HTTP 허용은 `false`, 프로필 자동 재시도는 `true`와 15000ms, 이메일 전체 제한은 발송 100건/분·검증 600건/분입니다. Gateway 주소·공유키를 모두 전달해야 Member 연동이 활성화됩니다. 기존 표준 `SPRING_DATASOURCE_URL`·`SPRING_DATASOURCE_USERNAME`·`SPRING_DATASOURCE_PASSWORD`도 Spring 설정 우선순위에 따라 사용할 수 있습니다. 다만 로그인 JWT를 활성화한 기존 파일 방식 Compose는 키 내용 입력으로 별도 전환해야 합니다. 파일 입력 호환성은 복구하지 않습니다.

배포는 이 저장소의 `deploy/service.yml` 만 사용하고, 네트워크 `louiekury-network` 에 붙습니다. 프로젝트 이름은 `deploy-service` 입니다. 바꾸려면 변수 `COMPOSE_PROJECT_NAME`, `DOCKER_NETWORK` 를 둡니다.

## Kafka 접속 설정

GitHub Environment `dev`와 `prod`의 Variables에 `KAFKA_BOOTSTRAP_SERVERS`를 등록합니다. 이슈 #77의 주소는 dev `192.168.10.137:9092`, prod `172.31.39.32:9092`입니다. 여러 브로커는 쉼표로 구분합니다.

두 배포 워크플로는 해당 Environment의 값을 읽고 빈 값이면 컨테이너 교체 전에 중단합니다. Compose는 값을 `--spring.kafka.bootstrap-servers=...` 실행 인자로 전달합니다. prod는 SSH 인자로 전달한 뒤 원격 Compose 프로세스에만 설정합니다. Kafka 값은 `.env`·임시 `actions.env` 파일과 Compose `environment:`에 넣지 않습니다. 기존 DB·Redis 등의 전달 방식은 유지합니다.

애플리케이션의 `spring.kafka.bootstrap-servers`는 `${KAFKA_BOOTSTRAP_SERVERS}`를 참조하며, Compose의 실행 인자가 우선합니다. 로컬 실행·Gradle 테스트에서도 Kafka 값을 파일 대신 프로세스 환경변수로 지정합니다.

```powershell
$env:KAFKA_BOOTSTRAP_SERVERS = 'localhost:9092'
.\gradlew.bat clean build
```

Bash에서는 `export KAFKA_BOOTSTRAP_SERVERS=localhost:9092`를 사용합니다. 이 값은 로컬 테스트용이며 배포 주소로 대체하지 않습니다.

`.\deploy\test-dev-preflight.ps1`과 `bash deploy/test-prod-cleanup.sh`는 Kafka 값 누락·공백 차단, 운영 SSH 전달, 환경 파일 제외와 Compose 실행 인자를 검사합니다. 실제 브로커 연결·인증·네트워크와 `advertised.listeners` 접근은 배포 환경에서 별도 확인해야 합니다. 이번 범위에는 테스트 이벤트 발행과 업무 이벤트 연동을 포함하지 않습니다.

## JWT 키

Environment `dev`의 기존 Secrets `AUTH_DEV_JWT_PRIVATE_KEY_PEM`·`AUTH_DEV_JWT_PUBLIC_JWKS`를 개발 워크플로가 공통 컨테이너 입력 `AUTH_LOGIN_JWT_PRIVATE_KEY_PEM`·`AUTH_LOGIN_JWT_PUBLIC_JWKS`로 매핑합니다. 운영 Environment `prod`에는 공통 이름의 Secrets로 별도 운영 키를 등록합니다. PEM은 실제 줄바꿈을 포함한 PKCS#8 RSA 개인키 원문이고 JWKS는 대응하는 공개키 JSON 원문입니다. 개발·운영 키는 분리하며 파일 경로 입력은 지원하지 않습니다.

워크플로가 Secrets를 Compose에 전달하고 Auth가 시작 시 내용과 키 대응·kid를 검증합니다. 환경변수에 개인키가 포함되므로 Docker 조회 권한을 제한하고 전체 환경변수·Compose 설정·키 내용을 출력하지 않습니다. 운영 SSH 전송용 환경 파일은 권한을 제한하고 실제 줄바꿈과 특수문자를 보존하며 배포 종료 시 삭제합니다. 배포 중 Runner가 강제 종료되면 임시 파일의 잔존 여부를 별도로 확인합니다.

Runner의 종료 처리는 원격 폴더 생성·업로드 전부터 등록하며 업로드 실패와 배포 SSH 실패에도 원격 삭제를 시도합니다. 원격 삭제도 실패하면 경고를 출력하고 작업 실패를 유지합니다. 네트워크 단절·EC2 접속 불가·Runner 강제 종료에서는 즉시 삭제를 보장할 수 없으므로 원격 임시 배포 폴더를 수동 확인해야 합니다.

원본 키 파일은 접근 제한된 암호화 저장소에 백업하고 컨테이너 실행 입력과 분리합니다. Secrets 변경 후 Auth를 재생성해야 적용됩니다. 일반 키 교체 시에는 새 개인키와 active kid를 함께 적용하고, 이전 유효 토큰을 유지하려면 이전 공개키를 JWKS에 일정 기간 함께 둡니다. 상세 절차는 [보안 문서](../docs/security.md#로그인-jwt-설정과-키-교체)를 따릅니다.

## 배포 확인

Actions 에서 개발 PC 배포 또는 운영 EC2 배포가 성공했는지 확인합니다. 실패 로그에는 비어 있는 키 이름만 나오고 값은 나오지 않습니다.

## 세션 API 호출 키 (#56)

GitHub Environment `dev`와 `prod`에 Secret `AUTH_SESSION_INTERNAL_KEY`를 각각 등록한다. 환경별로 추측 불가능한 별도 난수를 사용하며 해당 환경의 Gateway와 Auth에 같은 값을 주입한다. 예를 들어 암호학적으로 안전한 32바이트 난수의 64자 hex 표현을 사용할 수 있다. JWT 서명 키·기존 서비스 공유키와 재사용하지 않는다. 키 원문은 저장소·채팅·로그에 남기지 않는다.

개발·운영 워크플로는 이 Secret을 `deploy/service.yml`을 통해 컨테이너로 전달한다. `AUTH_LOGIN_JWT_ENABLED`의 배포 기본값은 `true`다. 활성화 시 현재 키는 필수이며 32~256자의 공백 없는 ASCII여야 한다. 이전 키 `AUTH_SESSION_PREVIOUS_INTERNAL_KEY`는 교체 기간에만 같은 이름의 선택 Secret으로 등록한다. 이전 키가 있으면 같은 형식을 검증한다.

두 워크플로는 키 검사를 교체 명령 전에 실행한다. 개발은 Docker 호출 전, 운영은 SSH·업로드 전에 차단한다. Compose 전체 설정도 `config --quiet`로 확인한 뒤에만 컨테이너를 교체한다. 키 누락·형식 오류·설정 오류가 있으면 기존 컨테이너를 교체하지 않는다. 로그인 비활성화 시 세션 키는 요구하지 않는다. 수동 Compose 실행에서도 로그인 활성화 전에 키를 준비해야 한다.

키 교체는 새 값을 현재 키, 직전 값을 이전 키로 설정하고 Gateway를 새 값으로 전환한 뒤 이전 값을 제거한다. Gateway가 외부 내부 키 헤더를 제거하고 자체 `X-Auth-Internal-Key`를 주입하는 연동과 TLS·네트워크 제한은 별도 적용이 필요하다. 이 저장소에서 Gateway 설정이나 GitHub Secrets 값을 생성·등록하지 않는다.

내 PC PowerShell에서는 `.\deploy\test-dev-preflight.ps1`, Bash에서는 `bash deploy/test-prod-cleanup.sh`로 실제 워크플로 본문을 모의 호출로 검증한다. 개발 검사도 CI에 포함한다. 운영 검사는 Docker Compose와 Node.js로 실제 환경 파일 해석과 현재·이전 키, 여러 줄 PEM·JWKS의 보존을 확인한다. 실제 배포·Secrets·Gateway 연동을 검증하는 명령은 아니다.
