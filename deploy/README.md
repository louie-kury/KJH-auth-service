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

## 설정을 바꾸는 방법

`deploy/service.yml` 에 컨테이너로 넣을 키를 적습니다. 값 자리는 `${변수이름}` 입니다. 배포할 때 GitHub Actions Environment `dev` 또는 `prod` 의 같은 이름 변수나 secret 이 그 자리에 들어갑니다. 비밀번호는 secret 으로 둡니다.

로컬 테스트는 저장소 루트의 `.env` 를 사용합니다. `.env.example` 을 `.env` 로 복사한 뒤 값을 채우고, 저장소 루트에서 다음을 실행합니다.

```bash
docker compose --env-file .env -f deploy/service.yml up
```

`.env` 는 커밋하지 않습니다. yml 에 `:-기본값` 이 있는 키는 `.env` 와 Actions 변수가 모두 없으면 그 기본값을 씁니다. `:?` 인 키는 값이 없으면 배포가 멈춥니다.

DB는 `MYSQL_URL`·`MYSQL_USERNAME`·`MYSQL_PASSWORD`, Redis는 `REDIS_HOST`·`REDIS_PORT`·`REDIS_PASSWORD`로 연결합니다. `DATA_SERVER_HOST`·`REMOTE_DB_*`·`JWT_SECRET`·`INTERNAL_AUTH_SECRET`은 Auth 배포 입력에서 제거했습니다. `AUTH_GATEWAY_SHARED_SECRET`·DB/Redis 비밀번호·메일 API 키·인증코드 HMAC 키는 Secrets로, 주소·불리언·숫자 정책은 Variables로 등록합니다.

Gateway 호출은 `GATEWAY_URL`·`ALLOW_HTTP`·`AUTH_GATEWAY_SHARED_SECRET`을 전달합니다. `ALLOW_HTTP=true`는 HTTP와 HTTPS를 모두 허용하며 실제 프로토콜은 URL이 결정합니다. HTTP는 격리된 내부 네트워크에서만 사용합니다. `MEMBER_PROFILE_CREATION_RETRY_ENABLED`·`MEMBER_PROFILE_CREATION_RETRY_DELAY_MS`와 `AUTH_SIGNUP_EMAIL_CODE_SEND_GLOBAL_LIMIT_PER_MINUTE`·`AUTH_SIGNUP_EMAIL_CODE_VERIFICATION_GLOBAL_LIMIT_PER_MINUTE`도 워크플로와 Compose에서 같은 이름으로 전달합니다.

배포는 이 저장소의 `deploy/service.yml` 만 사용하고, 네트워크 `louiekury-network` 에 붙습니다. 프로젝트 이름은 `deploy-service` 입니다. 바꾸려면 변수 `COMPOSE_PROJECT_NAME`, `DOCKER_NETWORK` 를 둡니다.

## JWT 키

Environment `dev`의 기존 Secrets `AUTH_DEV_JWT_PRIVATE_KEY_PEM`·`AUTH_DEV_JWT_PUBLIC_JWKS`를 개발 워크플로가 공통 컨테이너 입력 `AUTH_LOGIN_JWT_PRIVATE_KEY_PEM`·`AUTH_LOGIN_JWT_PUBLIC_JWKS`로 매핑합니다. 운영 Environment `prod`에는 공통 이름의 Secrets로 별도 운영 키를 등록합니다. PEM은 실제 줄바꿈을 포함한 PKCS#8 RSA 개인키 원문이고 JWKS는 대응하는 공개키 JSON 원문입니다. 개발·운영 키는 분리하며 파일 경로 입력은 지원하지 않습니다.

워크플로가 Secrets를 Compose에 전달하고 Auth가 시작 시 내용과 키 대응·kid를 검증합니다. 환경변수에 개인키가 포함되므로 Docker 조회 권한을 제한하고 전체 환경변수·Compose 설정·키 내용을 출력하지 않습니다. 운영 SSH 전송용 환경 파일은 권한을 제한하고 실제 줄바꿈과 특수문자를 보존하며 배포 종료 시 삭제합니다. 배포 중 Runner가 강제 종료되면 임시 파일의 잔존 여부를 별도로 확인합니다.

원본 키 파일은 접근 제한된 암호화 저장소에 백업하고 컨테이너 실행 입력과 분리합니다. Secrets 변경 후 Auth를 재생성해야 적용됩니다. 일반 키 교체 시에는 새 개인키와 active kid를 함께 적용하고, 이전 유효 토큰을 유지하려면 이전 공개키를 JWKS에 일정 기간 함께 둡니다. 상세 절차는 [보안 문서](../docs/security.md#로그인-jwt-설정과-키-교체)를 따릅니다.

## 배포 확인

Actions 에서 개발 PC 배포 또는 운영 EC2 배포가 성공했는지 확인합니다. 실패 로그에는 비어 있는 키 이름만 나오고 값은 나오지 않습니다.
