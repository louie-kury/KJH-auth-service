# BFF 세션의 Auth HTTP 저장 경계 (#92)

## 배경

Vercel의 Next.js는 사설 Redis 주소에 직접 접근할 수 없다. 기존 Redis와 브라우저의 난수 세션 ID 쿠키를 유지하면서, 이미 Redis에 연결된 Auth 서버가 BFF 토큰 보관을 담당한다.

## 결정

- `login` 안에 BFF 세션 입력 포트·서비스·Redis 출력 어댑터를 배치한다. 기존 JWT 검증기와 Auth 세션 상태 확인을 재사용한다. JWT 검증 결과에 서명된 절대 만료를 포함한다.
- 세션 저장·조회·삭제는 전용 POST API 세 개로 제공하고 `SessionCallerFilter`의 내부 호출자 인증을 적용한다. Gateway가 Vercel의 BFF 자격을 확인하고 Auth 내부 키를 주입하는 연동은 별도 작업이다.
- `refreshTokenRedisClient`의 기존 연결 설정을 재사용한다. 새로운 Redis·DB 테이블·클라이언트 설정·배포 비밀값을 추가하지 않는다.
- Auth의 `auth:session:` 검증 상태와 BFF의 `louie:bff:session:` 원본 토큰 보관을 분리한다. 난수 ID는 32바이트이며 Redis 키에는 SHA-256만 포함한다. 저장 JSON은 기존 Next.js 서버 세션 구조와 같다.
- 생성은 JWT·사용자 UUID·현재 활성 Auth 세션을 확인한다. 사용자 표시 정보는 인증된 BFF가 전달하는 스냅샷이며 계정 인가나 영속 계정 수정의 근거로 사용하지 않는다.
- Lua에서 Redis 시각으로 만료를 확인하고 NX·EXAT 저장을 한 번에 처리한다. 중복 키를 덮어쓰지 않으며 조회는 수명을 연장하지 않는다.
- 조회 시 JWT·계정 일치·Auth 활성 상태·저장 만료와 JWT 만료의 일치를 다시 확인한다. 비활성·만료·조회 부재는 404, 저장소 확인 불가는 503이다. 이 확인과 동시에 발생하는 폐기는 이후 보호 요청의 기존 Gateway 세션 확인에서도 차단한다.
- 삭제는 BFF 보관 키만 멱등으로 삭제한다. 기존 Auth Refresh Token 해시·로그인 상태는 변경하지 않으며 Auth 로그아웃은 기존 API의 별도 책임이다.

## 영향과 한계

Next.js는 기존 `createServerSession`·`readServerSession`·`deleteServerSession` 호출 계약을 유지하고 내부 구현만 HTTPS로 교체할 수 있다. HTTP 왕복과 Auth·Redis 의존성이 추가되므로 타임아웃·장애 구분을 유지하고 자동 재시도나 전역 토큰 캐시를 추가하지 않는다.

BFF 저장에는 기존 정책에 따라 원본 토큰을 보관하므로 Redis 접근 권한과 전송 경계를 보호해야 한다. Auth의 Refresh Token 검증 해시 정책은 유지한다. 자동 갱신·Rotation·토큰 보관 암호화 방식 변경은 이 결정에 포함하지 않는다.

Auth API만 배포해도 Vercel 연결이 복구되지는 않는다. Auth → Gateway → 프런트 순서로 구현·검증·배포하고 실제 Vercel 로그인과 보호 API 호출을 마지막에 확인한다.
