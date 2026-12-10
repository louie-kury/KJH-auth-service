# MySQL 영속성 구현에 Spring Data JPA 사용

상태 — 승인됨

## 배경

Auth Service는 JDBC로 가입 저장·중복 조회·로그인 조회와 갱신을 구현했다. 이슈 #13에서 기존 동작을 유지하며 JPA로 전환하고 이후 MySQL 영속성 개발에도 같은 방식을 사용하기로 했다.

## 결정

MySQL 접근에는 Spring Data JPA를 사용한다. 엔티티와 Repository는 `adapter/out/mysql` 내부에 두고 기존 애플리케이션 포트와 DB 스키마를 유지한다. 테스트 데이터 준비·정리와 DB 결과 확인에는 JDBC를 사용할 수 있다.

가입 저장과 로그인 커밋은 `TransactionTemplate`, `REQUIRES_NEW`, `JpaTransactionManager`로 처리한다. 실행과 커밋 실패를 어댑터에서 기존 오류로 변환하며 정상 반환은 커밋 완료를 의미한다. 로그인에서는 계정과 자격 증명에 각각 비관적 쓰기 잠금을 적용한다.

## 검토한 대안

JDBC를 유지하면 기존 SQL과 트랜잭션 코드를 그대로 사용할 수 있지만, 이후 JPA 개발과 영속성 구현 방식이 나뉜다. 트랜잭션을 단순히 `@Transactional`로 바꾸면 프록시에서 발생하는 커밋 예외가 메서드 내부의 오류 변환 범위를 벗어날 수 있다.

## 선택 이유와 영향

영속성 구현 방식을 JPA로 통일하되 기존 포트와 명시적인 커밋 경계를 보존한다. Hibernate는 `ddl-auto=validate`로 매핑만 검증하고 스키마 변경은 계속 Flyway로 관리한다. 기본 Flyway 자동 실행은 비활성화하므로 애플리케이션 시작 전에 세 테이블을 준비해야 한다. OSIV는 비활성화하여 웹 계층이 영속성 컨텍스트에 의존하지 않게 한다.

시각 생성은 `@Generated`에 `CURRENT_TIMESTAMP`를 명시하여 기존 DB 기준 초 단위 시각을 유지한다. Hibernate JDBC 오류·경고 로그는 중복 값 원문 노출을 막기 위해 끄고, 어댑터에서 예외 종류만 기록한다. JPA의 flush·커밋 시점과 잠금 동작은 실제 MySQL 통합 테스트로 검증한다.
