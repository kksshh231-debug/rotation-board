# 순환 보드

작업 순환(로테이션) 보드 안드로이드 앱. 설계는 [docs/SPEC.md](docs/SPEC.md), 참조 구현은 [docs/reference-v3.html](docs/reference-v3.html).

- `core/` : 안드로이드에 의존하지 않는 순수 Kotlin (순환 엔진, 텍스트 파서, v3 JSON)
- `app/` : Jetpack Compose 앱 (DataStore, ML Kit 한국어 OCR)

## 교대 알람

- 다음 한 건을 `AlarmManager` 에 예약하고, 울릴 때·데이터 변경·앱 시작·재부팅 때 다시 예약한다.
- 일자 이동이 켜져 있으면 운영 요일(선택이 없으면 월~토)에만 울린다.
- 팝업 크기는 전체화면 · 상단 배너 · 작은 바(1줄 알약) 중에서 고른다. 작은 바는 '다른 앱 위에 표시' 권한이 필요하고,
  권한이 없거나 잠금 화면이면 상단 배너로 알린다.
- '소리+진동' 은 재생 전용 서비스가 알람음을 직접 재생한다(알람음 선택·점점 커지게). 서비스를 시작할 수 없으면
  (정확한 알람 미허용 등) 기본 알람음 알림으로 대신한다. 다시 알림 예약은 재부팅하면 사라진다.
- 알람 출력은 휴대폰+이어폰 · 이어폰만 · 휴대폰만 중에서 고른다. 실제 라우팅은 기기·OS에 따라 다를 수 있다.
- 울리는 동안 이어폰의 통화/재생 버튼을 700ms 안에 두 번, 또는 '다음 곡' 신호 한 번으로 끌 수 있다(설정에서 켠 경우).
  이때 듣던 음악은 알람이 끝날 때까지 멈춘다.
- 앱을 설정에서 '강제 종료'하면 다시 열기 전까지 알람이 울리지 않는다.

## 빌드

```bash
./gradlew :core:test :app:assembleDebug
```

push 하면 GitHub Actions 가 debug APK 를 Releases 에 올린다(브랜치는 prerelease, `v*` 태그는 정식 릴리스).

debug 키는 CI 실행마다 새로 만들어지므로, 이전 APK 위에 덮어 설치하려면
저장소 시크릿 `DEBUG_KEYSTORE_BASE64`(비밀번호 `android`, alias `androiddebugkey` 인 debug keystore)를 등록한다.

## 웹(v3) 데이터 옮기기

HTML 의 '내보내기'는 시간표만 담는다. 전체를 옮기려면 브라우저 콘솔에서 아래를 실행해 복사한 내용을
`.json` 파일로 저장한 뒤 앱에서 가져온다.

```js
copy(JSON.stringify(Object.fromEntries(Object.entries(localStorage).filter(([k]) => k.startsWith("v3_")))))
```

## 참조 HTML 과 다른 점 (명세 우선)

- 구간이 끝나면 뒤에 빈 시간이 있어도 즉시 +1 한다.
- 기본 순서에서 묶음의 짝 칸을 순환에서 빼지 않는다.
- 자정을 넘긴 근무는 시작한 날짜 기준으로 요일·일자 보정을 계산한다.
- 예시 시간표와 기본 인원 없이 빈 상태로 시작한다.
