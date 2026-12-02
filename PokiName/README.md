# PokiName

포키 서버용 한글닉 플러그인. 머리 위 이름표, Tab 목록 이름, Tab 위 환영 문구를 처리한다.

TAB 플러그인이 아크라이트에서 모드 차원 이동(레이드 텔포 등)을 막아서 대신 만든 것.
**패킷을 건드리지 않고 Bukkit 기본 API만 쓴다.**

## 빌드

```
mvn package
```

또는 GitHub Releases 에서 jar 받기.

`target/PokiName-<버전>.jar` 를 서버 `plugins` 폴더에 넣는다. (Java 21, Spigot API 1.21.1)

## 명령어 (OP)

| 명령어 | 설명 |
| --- | --- |
| `/한글닉 설정 <마크닉> <한글닉>` | 한글닉 지정 (접속 중인 플레이어만) |
| `/한글닉 해제 <마크닉>` | 한글닉 지우기 |
| `/한글닉 목록` | 등록된 한글닉 보기 |
| `/한글닉 바이옴` | 지금 바이옴이 어떻게 읽히는지 (한글 이름 확인용) |
| `/한글닉 순위확인 [코블달러]` | 순위가 어떤 돈을 읽는지, 제외 목록, 1~5등, 1등 NPC 명령어 결과 |
| `/한글닉 순위적용 [코블달러]` | 지금 1등으로 NPC 명령어 바로 다시 실행 |
| `/한글닉 리로드` | config.yml 다시 불러오기 |

영어로는 `/pnick set|remove|list|reload`. 권한: `pokiname.admin` (기본 OP)

## 칭호

칭호는 두 종류 — **이미지 칭호**(리소스팩 배지)와 **글씨 칭호**(리소스팩 없이 `/칭호 만들기` 로 바로). 칸이 따로라 하나씩 같이 장착한다.

머리 위 (최대 세 줄, 없는 건 빠지고 당겨짐):

```
   [이미지 배지]
    [글씨 칭호]
   [마을] 한글닉
```

- 글씨 칭호·마을은 한글닉 이름표 글씨 안에 넣음 → 사람당 엔티티 수 그대로
- 마을 표시는 PokiTown 필요, `title.town.enabled` 로 켬 (처음엔 꺼짐). 주민만 (알바는 안 붙음)
- Tab·채팅 이름 앞 칭호: 이미지 칭호 > 글씨 칭호 순으로 하나만
배지 이미지는 [PokiTitles-RP](../PokiTitles-RP/) 리소스팩이 있어야 보인다 (없으면 네모 글자로 보임).

| 명령어 | 설명 |
| --- | --- |
| `/칭호` | 내 칭호 목록 — 글씨를 누르면 장착 |
| `/칭호 장착 <칭호>` / `/칭호 해제 [이미지\|글씨\|전체]` | 칭호 장착 (종류에 맞는 칸으로) / 빼기 |
| `/칭호 만들기 <이름> <색>` | 글씨 칭호 바로 만들기 — 색 이름 `분홍` · `노을`(그라데이션) · `분홍-하늘`(두 색 섞기) 또는 `#FF7F7F`, `#FF7F7F-#FFD36B` |
| `/칭호 색` | 쓸 수 있는 색 이름 목록 (그 색으로 보이고, 누르면 만들기 명령어가 채팅창에 채워짐) |
| `/칭호 수정 <글씨 칭호> <색>` | 글씨 칭호 색 바꾸기 |
| `/칭호 삭제 <글씨 칭호>` | 글씨 칭호 지우기 (가진 사람들한테서도 회수) |
| `/칭호 지급 <마크닉> <칭호\|전체>` | 칭호 주기 (접속 안 해도 됨, 처음 받은 칭호면 자동 장착) |
| `/칭호 회수 <마크닉> <칭호\|전체>` | 칭호 뺏기 |
| `/칭호 보기 <마크닉>` | 가진 칭호 보기 |
| `/칭호 최초` | 서버 최초 획득 기록 |
| `/칭호 최초초기화 <칭호\|전체>` | 최초 기록 지우기 (가진 칭호는 그대로) — 오픈 직전에 `전체` 한 번 |
| `/칭호 전체` | 칭호 목록 |
| `/칭호 리로드` | titles.yml 다시 불러오기 |

칭호는 한글 이름으로 쓴다. 띄어쓰기는 `_` 로 (`/칭호 지급 애츄 포켓몬_마스터`), 그냥 띄어 써도 됨. Tab 자동완성 지원.
영어로는 `/ptitle`. 권한: `pokiname.title` (모두, 보기·장착), `pokiname.title.admin` (OP, 지급·회수·리로드)

- **서버 최초**: 칭호를 서버에서 처음 받으면 전체 채팅 + 화면 큰 글씨 + 효과음 (config `title.first`). 이미지 칭호를 하나씩 지급할 때만 (`전체` 지급·글씨 칭호는 안 침). 칭호별로 끄려면 titles.yml 에 `announce-first: false`. 기록은 `first-titles.yml`
- 지급은 콘솔에서도 됨 → 다른 플러그인 보상(후원 보상, 체육관 클리어 등)에서 `칭호 지급 {player} 후원자` 식으로 연결
- 칭호 목록: `plugins/PokiName/titles.yml` (명령어 이름, 칭호 이름, 배지 글자 코드, Tab·채팅 글씨, 등급)
- 가진 칭호: `plugins/PokiName/player-titles.yml`
- 설정: config.yml 의 `title` (배지 높이 `gap`, 크기 `scale`, 끄기 `overhead`), `tab-name` / `display-name` 의 `{title}`
- 배지는 이름표와 같은 방식 (텍스트 디스플레이, 패킷 미사용, 본인 화면엔 안 보임)

### 새 칭호 추가

1. 배지 PNG 를 `PokiTitles-RP/assets/poki/textures/font/titles/` 에 넣기 (가로·세로 256px 이하)
2. `PokiTitles-RP/assets/minecraft/font/default.json` 에 글자 코드(다음 번호, 예: `\ue115`) 추가, `VERSION` 올리기
3. `titles.yml` 에 같은 `glyph` 로 한 줄 추가 → `/칭호 리로드`

## 명령어에 한글닉 쓰기

`config.yml` 의 `nick-commands` 에 적힌 명령어는 한글닉으로 쳐도 돼요 (예: `/tpa 애츄`).
`"명령어 낱말": [바꿀 자리]` 형식이고, 자리는 명령어 낱말 다음부터 1번이에요. 플레이어가 직접 친 것만 바꾸고 콘솔·자동 실행은 그대로.

## 동작 방식

- **머리 위 (`nametag.mode: display`, 기본)**: 스코어보드 팀으로 원래 이름표를 숨기고, 텍스트 디스플레이 엔티티를 매 틱 머리 위로 옮긴다. 본인에게는 `hideEntity` 로 안 보이게 한다.
  - 접속·차원 이동 직후 `spawn-delay-ticks`(기본 1초) 동안은 띄우지 않음 (로딩 중 잔상 방지)
  - 8칸 넘게 순간이동하면 옮기지 않고 새로 만듦
  - 5초마다 주인 없는 이름표 엔티티 정리
  - `see-through` 기본 false (셰이더 + 비 올 때 가려지는 문제)
- **머리 위 (`nametag.mode: prefix`)**: 팀 접두사로 "한글닉 마크닉" 형태
- **Tab 목록**: `setPlayerListName`
- **Tab 위/아래 문구**: `setPlayerListHeaderFooter`, 접속·퇴장 때 갱신

## 다른 플러그인에서 쓰기 (PlaceholderAPI)

PlaceholderAPI 가 있으면 자동 연결. 홀로그램(DecentHolograms)·스코어보드·Skript 등에서 사용.

| placeholder | 내용 |
| --- | --- |
| `%pokiname_nick%` | 그 플레이어의 한글닉 (없으면 마크닉) |
| `%pokiname_nick_<마크닉>%` | 마크닉으로 한글닉 찾기 — 접속 안 해도 됨 |
| `%pokiname_money_<n>%` | 소지금 n등 한 줄 (`money-rank.line` 형식) |
| `%pokiname_money_<n>_nick%` / `_name` / `_value` / `_raw` | n등 한글닉 / 마크닉 / `$7,199` / 숫자 |
| `%pokiname_cobble_<n>%` (+ `_nick` 등) | 코블달러 n등 (`92,415C`) |
| `%pokiname_biome%` | 지금 바이옴 한글 이름 (`난초 늪`), 없으면 `Orchid Swamp` 식 — `biomes.yml` 에서 수정 |
| `%pokiname_biome_1%` / `_2%` | 긴 바이옴 이름 두 줄로 (`biome.max-length`) |
| `%pokiname_title%` / `%pokiname_title_name%` | 장착한 이미지 칭호 색 글씨 / 이름만 |
| `%pokiname_text_title%` | 장착한 글씨 칭호 |
| `%pokiname_list_title%` | Tab 규칙 결과 (이미지 > 글씨) |
| `%pokiname_town%` | 마을 이름 (PokiTown) |

### 코블달러 순위

CobbleDollars 모드가 `<월드>/cobbledollarsplayerdata/<uuid>.json` 에 저장한 값 + 접속 중인 사람은 모드에서 실시간 값(리플렉션).
파일은 바뀐 것만 다시 읽음. 설정은 `cobble-rank`. 겜블 모드 순위판(`/gpleaderboard`) 대신 씀.

### 소지금 순위

Vault(Essentials 돈)로 `interval-seconds`(기본 10초)마다 직접 계산. Essentials `baltop` 은 누가 `/baltop` 을 쳐야 갱신돼서 대신 만듦.
돈 1 미만은 빼고, 금액은 `$7,199` 처럼 쉼표·소수점 버림. 설정은 config.yml 의 `money-rank`.
1등이 바뀌면 `on-first-change` 명령어를 콘솔로 실행 (기본: Citizens 7번 NPC 이름을 1등 한글닉으로, 스킨을 1등 스킨으로). 실행할 때 콘솔에 1등 이름이 찍히고, 명령어가 안 먹히면 경고가 뜬다. `/한글닉 리로드` 하면 다시 한 번 적용.

## 파일

- `plugins/PokiName/config.yml` — 문구·색·이름표 설정
- `plugins/PokiName/nicknames.yml` — 저장된 한글닉 (UUID 기준)
- `plugins/PokiName/titles.yml` — 칭호 목록
- `plugins/PokiName/player-titles.yml` — 플레이어별 가진 칭호 / 장착 칭호

## 빌드 자동화

main 에 올리면 GitHub Actions 가 빌드하고, pom.xml 버전이 새로우면 Releases 에 jar 를 올린다.

## 버전

- 2.0.5 — 이미지 칭호 추가: 재앙을 길들인자 (E120, PokiTitles-RP 1.7.1)
- 2.0.4 — 이미지 칭호 7개 추가: 브론즈·실버·골드·플래티넘·마스터·랭크배틀왕 (랭크) · 뮤츠의 선택받은자 (E119~E11F, PokiTitles-RP 1.7.0)
- 2.0.3 — 글씨 칭호 색을 이름으로 (`분홍`, `노을`, `분홍-하늘`), `/칭호 색` 으로 색 목록(그 색으로 보이고 누르면 명령어 채우기)
- 2.0.2 — 글씨 칭호는 줄 때 '서버 최초' 기록·알림 안 함 (이미지 칭호만)
- 2.0.1 — 채팅에 한글닉 ("한글닉: 메시지", NickName 플러그인이 하던 것). config `chat.enabled` · `chat.format`
- 2.0.0 — 글씨 칭호(`/칭호 만들기·수정·삭제`, 그라데이션 색) + 장착 칸 2개(이미지·글씨 하나씩, 옛 장착은 이미지 칸으로 · player-titles.yml.old 백업) + 머리 위 마을 표시(PokiTown, `title.town.enabled` — 처음엔 꺼짐). Tab 은 이미지 > 글씨 하나만. 칭호 파일 저장 비동기, 이름표 글씨는 바뀔 때만 갱신
- 1.8.0 — 예전 NickName 플러그인 합치기: 처음 켤 때 plugins/NickName/config.yml 닉네임을 한글닉으로 가져옴(이미 있는 사람은 그대로), `/한글닉 가져오기 [덮어쓰기]`, `/닉네임설정 <플레이어> <닉|삭제>` 호환, NickName 이 꺼져 있으면 `%nickname_name%`·`%nickname_raw%` 도 한글닉으로 대답
- 1.7.4 — 칭호 `포키_1호_커플` (배지 E118)
- 1.7.3 — 새 칭호 3개 (미싱노 챔피언·이브이의 친구·뮤의 선택받은자, 배지 E115~E117). titles.yml 이 옛 버전이면 새 기본 칭호만 덧붙임 (서버에서 고친 칭호는 그대로)
- 1.7.0 — 명령어에 한글닉 쓰기: `/tp`·`/tpa`·`/마을 초대·강퇴·양도`·`/cobbledollars query` 에 한글닉을 치면 마크닉으로 바꿔 실행 (`nick-commands` 로 명령어 추가·빼기, 옛 config 자동 추가). 실제 마크닉이 먼저, 같은 한글닉이 여럿이면 안내만. 플러그인 명령어는 Tab 자동완성에 한글닉도
- 1.6.2 — 소지금 순위: 읽을 돈 플러그인 고르기(`money-rank.economy`), 지금 읽는 곳 로그. 1등 NPC: 한글닉만 바뀌어도 다시 적용, 서버 켠 직후·Citizens 켜지기 전엔 미뤘다 실행(예전엔 실패해도 다시 안 함), 없는 NPC 번호 경고. `/한글닉 순위확인`·`순위적용` 추가
- 1.6.1 — 옛 config 의 Tab·채팅 이름에 칭호 자리(`{title}`) 자동 추가, 칭호 글씨 굵게 뺌, 칭호 서버 최초 공지(`/칭호 최초`, `/칭호 최초초기화`), `/한글닉 바이옴` 확인 명령어, 1등 NPC 이름도 한글닉으로(옛 config 자동 추가) + 명령어 실패 경고, 순위 공통 제외 `rank-exclude`(쉼표 글자도 됨), config 문법 오류 경고(오류면 자동 고치기 안 함), 한글 이름 없는 바이옴은 콘솔에 알림
- 1.6.0 — 칭호 20개 새 디자인으로 교체, 칭호를 한글 이름으로 (옛 영어 id 는 자동 변환, 옛 titles.yml 은 titles.yml.old 로 백업)
- 1.5.0 — 칭호 (머리 위 배지 + Tab·채팅 색 글씨, `/칭호`, `%pokiname_title%`)
- 1.4.0 — 바이옴 한글 이름 (`%pokiname_biome%`), 긴 이름 두 줄 나누기
- 1.3.0 — 코블달러 순위 추가, 순위 공통 코드 정리
- 1.2.2 — 순위 제외를 한글닉으로도 가능, 켜질 때 순위 설정을 콘솔에 표시
- 1.2.1 — 1등이 바뀌면 명령어 실행 (`on-first-change`, 1등 NPC 스킨 자동 변경)
- 1.2.0 — PlaceholderAPI 연결(한글닉 조회), 소지금 순위 실시간 계산
- 1.1.2 — 벽 너머 보이기 기본 끔, 높이 0.6
- 1.1.1 — 이름표 잔상 수정
- 1.1.0 — 한글닉만 보이는 display 모드
- 1.0.0 — 팀 접두사 이름표, Tab 이름, 환영 문구
