# 작업 순환(로테이션) 보드 안드로이드 앱 설계 명세서 (1단계)

본 문서는 `docs/reference-v3.html`의 순환 계산 로직·데이터 모델·화면을 **순수 Kotlin + Jetpack Compose** 네이티브 안드로이드 앱으로 구현하기 위한 명세서다.

---

## 1. 목표 및 원칙
- **100% 범용 설계**: 특정 회사·현장·교대조·인원 수·시간표 이름을 코드나 예시 데이터에 고정하지 않는다.
- **오프라인·무비용**: 외부 유료 API 없이 기기 안에서만 동작한다(OCR 포함).
- **단일 순환 엔진**: 보드·시간표·작업자 명단이 모두 하나의 순수 Kotlin 엔진(`RotationEngine`) 결과를 공유한다.
- **단계 분리**: 1단계는 핵심 순환 기능 + OCR/텍스트 자동 입력 + JSON 백업/복원에 집중하고, 홈 화면 위젯·백그라운드 정시 알람은 2단계로 둔다.

---

## 2. 기술 스택
- 언어/UI: **Kotlin**, **Jetpack Compose (Material 3)**, 다크 테마 기본
- 상태/저장: **DataStore** 또는 **Room** (JSON 직렬화 `kotlinx.serialization`)
- OCR: **Google ML Kit Text Recognition (Korean)** — 온디바이스 무료(`com.google.mlkit:text-recognition-korean`)
- 이미지/공유: Android Photo Picker + `ACTION_SEND` (`text/plain`, `image/*`) 인텐트 수신
- 빌드: **GitHub Actions** (debug/release APK 자동 빌드 및 Releases 업로드)

---

## 3. 핵심 5단계 데이터 모델 (참조: `docs/reference-v3.html`)

### ① 순환 순서 (기본 로테이션)
- 두 구역(예: `RH` 개수, `LH` 개수)의 슬롯 개수 동적 설정 → 총 슬롯 수 `N = rhCount + lhCount`
- 패턴 기본값 지원 및 슬롯 번호 `1..N`

### ② 지정 작업순서 (다중 그룹)
- `customEnabled: Boolean`
- `customGroups: List<String>` — 그룹을 여러 개 추가 가능하며, **각 그룹이 독립적으로 순환**한다.
- 예: 그룹 A `"2,3,4,5,6,9,10,11,3"` (끝 토큰이 앞 토큰과 같으면 `prefix=[2]`, `cycle=[3,4,5,6,9,10,11]`로 ρ-루프 파싱) / 그룹 B `"1,7,8"`
- `쉼`/`휴식` 토큰은 `{ type: "rest" }`로 처리
- 지정 작업에 없는 칸은 "순환 제외"(자동 비활성), 사용자가 직접 끈 칸은 "작업 OFF"로 구분한다.

### ③ 일반 / OFF / 묶음 작업
- `offSlots: Set<Int>` — 순환 작업이지만 일시 OFF 처리된 슬롯
- `bundles: List<Bundle(head: Int, members: List<Int>)>` — 2명 이상이 짝을 이루는 묶음 작업
  - **중요**: 칸 수(`N`)와 작업자 수(`N`)를 **절대 줄이거나 합치지 않는다**.
  - 모든 작업자는 자기 번호 칸에 1:1 소속되며, 묶음은 대표/짝 양쪽 모두 `+` 표기(예: `2+9`·`9+2`, `3+6`·`6+3`)와 **동일 글자색**으로 강조한다.

### ④ 작업 시간 (단일 목록 · 구간별 독립 설정)
- `scheduleRows: List<ScheduleRow>` — A/B로 나누지 않고 단일 목록으로 관리한다.
- 각 `ScheduleRow` 필드:
  - `id: String`
  - `start: String`, `end: String` (`HH:mm`, 자정 넘김 지원)
  - `kind: String` (`작업` | `휴식` | `점심` | `기타`)
  - `rot: Boolean` (`+1` 순환 여부 — **구간이 끝날 때마다 예외 없이 바로 +1**, 첫 구간 무시 버그 금지!)
  - `enabled: Boolean` (ON/OFF)
  - `paused: Boolean`, `pauseUntil: String` (`YYYY-MM-DD`, 선택)
  - `override: Boolean` (개별 주기·요일 직접 지정)
  - `weeks: Int` (`1..8`주마다)
  - `startDate: String` (`YYYY-MM-DD`)
  - `days: List<Int>` (`1=월 .. 7=일`, 빈 목록이면 매일)
  - `label: String` (구간 이름, 예: 오전/오후/야간 등 자유 입력)
- 필터: `전체 보기` / `오늘 적용만`
- 일자 이동(`dayRot`):
  - `enabled`, `baseDate`, `days`(운영 요일)
  - 운영 요일 경과일마다 자동 `+1`
  - `◀ / ▶` 수동 보정은 `autoSync`를 끄지 않고 **당일 오프셋(`manualDate`, `manualOffset`)**만 변경 (`현재` 버튼으로 초기화)

### ⑤ 작업자 · 로그
- 작업자 `N`명(`id: "0"..`, `name`, `on: Boolean`)
- 번호순(`1번 → N번`) 정렬 고정
- 강조 작업자(`myWorkerId`): 보드에서 `★` 반짝임(twinkle) 애니메이션으로 표시 (묶음 글자색은 가리지 않음)
- 일별 첫 시작 로그(`dailyLogs`) 기록 및 조회

---

## 4. 순환 계산 규칙 (`RotationEngine`)
1. `isRowActiveToday(row, now)`로 오늘 적용되는 구간만 필터링한다.
2. 자정 넘김을 정규화해 현재 시각 기준 `rotStep`을 구한다.
   - `rot == true`인 완료된 구간 **1개당 `rotStep += 1`** (첫 구간을 건너뛰지 말 것!).
   - 행 사이 빈 구간은 `휴식/식사 중`으로 표시하고 직전 `rotStep`을 유지한다.
3. `totalStep = max(0, rotStep + dayAutoOffset + manualTodayOffset)`
4. 그룹별로 `homeOf`(자기 번호 칸의 최초 위치)를 구한 뒤:
   - `h >= P && C > 0`이면 `target = P + ((h - P + totalStep) % C)`
   - 그 외는 `target = h`
5. 유닛 테스트 필수:
   - ρ-루프(`prefix` + `cycle`) 파싱 및 8구간 연속 +1 이동 검증
   - 자정 넘김 구간(`23:40~00:30`) 검증
   - `override` 2주 주기·특정 요일 필터링 검증
   - `dayRot` 휴일 스킵 및 당일 수동 오프셋 유지 검증

---

## 5. 스샷(OCR) 및 텍스트 자동 입력 (신규 핵심 기능)
- **진입 경로**:
  1. 앱 내 `자동 입력` 버튼 → 사진 선택(갤러리/스크린샷) 또는 카메라
  2. 앱 내 텍스트 직접 붙여넣기
  3. 외부 앱에서 텍스트·이미지 **공유(`ACTION_SEND`)**로 열기
- **추출(파싱) 대상**:
  - 시간 구간 (`HH:mm~HH:mm`, `HH:mm - HH:mm`, `0700~0800` 등)
  - 지정 작업순서 (`2,3,4,5,6,9,10,11,3` 또는 `2→3→4`)
  - 묶음 작업 (`2+9`, `3+6`, `2/9`)
  - 작업자 이름 목록 (`1. 홍길동`, `1 홍길동` 등 번호+이름 패턴)
- **적용 전 미리보기 필수**:
  - 추출 결과를 바로 덮어쓰지 않고 **미리보기 시트**에서 체크박스·직접 수정 후 `선택 항목 적용`을 눌러야 반영된다.
  - 인식률이 낮은 숫자(`3↔8`, `1↔7`)를 사용자가 쉽게 고칠 수 있게 각 항목을 인라인 편집 가능하게 만든다.
- **JSON 백업/복원**:
  - `reference-v3.html`의 `v3_meta`, `v3_bundles`, `v3_off_slots`, `v3_sched_rows`, `v3_day_rot`, `v3_w_*` 구조를 가져오고 내보낼 수 있는 호환 버튼을 제공한다.

---

## 6. 2단계 확장 예정 (이번 범위 제외)
- 홈 화면 위젯(AppWidget / Glance): 현재 내 작업 번호·다음 교대 시각 표시
- 교대 정시/사전 알림(`AlarmManager`): 알림·진동으로 교대 시각 안내

---

## 7. 화면 구성
- 하단 3탭: `순환 보드` / `작업 시간` / `작업자 · 로그`
- 상단 고정 배너: 현재 시각·진행 구간·강조 작업자 위치·`연동 ON / 수동`·`◀ / 현재 / ▶`·일자 보정 표시
- 카드 접기/펼침 유지: `순환 · 지정 작업순서 설정(일반/묶음 모드 포함)`, `투입 인원 · 시작 로그`, 구간별 `개별 ▾` 설정
- 모든 버튼·입력 요소는 터치 영역 44dp 이상 확보, `<input type="time">` 대체 머티리얼 타임피커 적용
