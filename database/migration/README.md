# Flyway 마이그레이션

- 파일명: `V{번호}__{설명}.sql` (예: `V1__init_schema.sql`, `V2__seed_data.sql`)
- 대상 스키마: `ledger` (Flyway 가 없으면 생성)
- 백엔드 빌드 시 이 폴더가 `classpath:db/migration` 으로 복사되어 jar 에 포함된다 (`backend/build.gradle` processResources)
- **이미 적용된 마이그레이션 파일은 수정하지 않는다.** 변경은 항상 새 버전 파일로 추가
- 마이그레이션 추가 후 `database/schema.sql` 스냅샷과 `docs/DATABASE.md` 를 갱신
