# Dayline · ALEPH T06
Plan → Do → See 다이어리. 본인 데이터는 직접 입력하며 샘플 자동 생성 없음.

## 실행 (기존 IntelliJ 프로젝트)
- Java 21, 원본 Spring Boot 4.0.10, Gradle Wrapper 9.9.4, Neon PostgreSQL. JPA 대신 Spring JDBC(JdbcTemplate)를 사용한다. 트랜잭션/행 잠금/고유 제약과 집계 SQL의 동작을 명시하기 위한 선택이다. 기존 DB URL·계정·비밀번호는 재사용한다.
- 기존 서버 중지 → 원본 프로젝트를 별도 백업 → ZIP 안 pds-diary 폴더 **내용**을 기존 프로젝트 루트에 덮어쓴다. `.idea`는 포함하지 않았으므로 기존 로컬 Run Configuration 유지. 백업 폴더를 Git에 올리지 않는다.
- IntelliJ에서 Gradle Reload All Gradle Projects. Run Configuration의 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`는 로컬 환경 변수로만 지정. `DB_URL`은 `jdbc:postgresql://호스트/neondb?sslmode=verify-full` 형식 권장; URL에 비밀번호를 넣지 않는다. TLS 검증 및 기존 연결 옵션은 Neon Java 안내에 따른다. `Store as project file` 체크 해제 유지.
- PdsDiaryApplication 실행, http://localhost:8081 접속. `PORT` 환경 변수가 있으면 그 값 사용. 서버 시작 때 `schema.sql`의 CREATE TABLE IF NOT EXISTS로 테이블 6개 생성. 기존 데이터 삭제/샘플 입력 없음. 동일 이름의 다른 구조 테이블이 있는 DB에는 적용하지 말고 별도 DB 사용.
- GitHub에는 `.idea`, `.env`, 비밀값, 실제 내보내기 파일, 로그, 검증용 개인 캡처를 올리지 않는다. 서버 배포 시 DB 환경 변수는 호스팅의 비밀 환경 변수 설정에 넣는다. Dockerfile 제공. 배포 서비스 무료 조건·공개 HTTPS URL은 실제 배포 단계에서 확인한다.

## 데이터 규칙
`contracts/pds-schema-v2.json`과 `src/main/resources/schema.sql` 참고. 계획 기간을 선택하여 회고한다. 계획 수는 계획 자체의 개수가 아닌 해당 계획의 삭제되지 않은 할 일 수. 완료는 현재 상태, 지연은 KST 오늘보다 이른 미완료 마감일, 막힘은 실행 기록에 비어 있지 않은 사유가 있는 할 일의 고유 수. 예상/실제는 분 단위 합계, 차이는 실제-예상. 실행 기간은 KST로 입력하고 DB는 timestamptz, API UTC ISO 문자열, 화면 KST. 기록이 없는 집계는 0. 할 일 삭제는 soft delete; 실행/완료 이력은 export에 남으나 집계 제외. 완료 취소는 현재 완료 행 삭제, 재완료는 새 현재 완료 행 생성. 완료 요청 동시 중복은 DB PK로 방지. 회고 개선점은 저장하고 다음 계획 생성 시 carryover에 복사하고 FK 연결. 연결된 회고는 수정 잠금. 다음 계획은 원래 계획 종료 이후 시작.

## 안전 범위
T06에는 회원가입/로그인/인증 없음. 링크를 아는 누구나 읽고 변경 가능하므로 공개해도 괜찮은 실습용 기록만 입력한다. 공개 DB 자격증명은 노출하지 않고 앱 서버를 통해서만 접근한다. DOM에 사용자 값을 textContent/입력 value로 넣고 CSP를 적용한다. 서버 SQL 바인딩과 정렬 허용 목록 사용. 접근제어는 T07의 별도 구현 대상이며 현재는 사용자별 데이터 보호가 되지 않는다. T07에서는 T06 제출 고정 커밋과 별도 공개 배포를 유지하고, 인증 버전의 DB와 배포를 분리한다.

## 검증
- `gradlew.bat test`는 시간대/분 계산 단위 검사. 실제 DB 접속을 검증하지 않는다.
- `python tests/test_api.py --isolated-test-db --port 8081`은 별도 합성 검사 전용 DB에 연결한 로컬 앱에만 실행한다. **제출용 production DB에서는 절대 실행하지 않는다.** 합성 기록이 남는다. 새로운 Neon branch/DB에서 시작해 검사 후 production 설정으로 되돌린다. 합성 branch를 production에 합치지 않는다.
- 실제 수기 검증: 본인 계획 1개 등록→수정 이력 최초 값 비교→실제 할 일 5개 이상 저장→CRUD(삭제 후에도 5개 이상 유지), 검색/필터/동일 키 정렬 확인→실행 3개 이상 직접 입력(실제 시작/종료/소요/막힘)→완료 연속 클릭, 완료 취소 확인→회고 7개 값·근거 대조→개선점 저장, 다음 실제 계획에 반영→전체 JSON 내보내기, F5/새 시크릿 창에서 ID·값 유지 확인.
- XSS는 합성 문자열 `<script>window.pdsXss=1</script>`을 테스트용 할 일 제목으로 입력하고 실행되지 않는지 확인(콘솔 `window.pdsXss`는 undefined), 테스트 기록은 삭제. DB의 soft-delete 보존 특성 때문에 합성 공격 문자열 검사는 별도 테스트 DB 사용 권장.
- 제출 직전 실제 기록 ≥1 계획, 해당 계획 ≥5 할 일, ≥3 실행, 회고 집계 nonzero, 공개 안내, 수정 이력, 개선 반영, 내보낸 파일, 비밀값 노출 여부(소스/이력/응답/콘솔), HTTPS 시크릿 접속, 40자리 full commit 고정 URL 확인. 검증 문서에는 실제 수행 결과만 작성한다.
