# 팀 명세 참조

백엔드는 [도메인별 레이어드 아키텍처](context/domain/backend-architecture.md)를 따른다. 업무 API는 `team.dresscode.domain.<도메인>.controller`에 구현하고 서비스 호출과 데이터 접근을 해당 도메인의 계층으로 분리한다.

API나 도메인 동작을 변경할 때 앱이 참조하는 `context/README.md`에서 관련 명세를 찾는다. API 변경 리뷰에는 `context/skills/review-api-change/SKILL.md`를 참고한다. 서브모듈 디렉터리가 비어 있으면 앱 루트의 README에 있는 초기화 명령을 확인한다.

API 구현·리뷰 시 [첫 연동 가이드](context/api/first-integration.md)를 읽는다. 변경한 컨트롤러·DTO의 필드와 응답 코드를 같은 버전의 `/v3/api-docs` 및 실제 응답과 대조한다. 프론트에 전달할 때 확인한 백엔드 리비전을 함께 기록한다.
