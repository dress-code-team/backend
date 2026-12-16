# 첫 배포 절차 (운영 환경 하나)

[인프라 구성 계획](infrastructure.md)의 EC2 + RDS + S3 + CloudFront를 서울 리전(`ap-northeast-2`)에 만든다. 시험 서버, 자동 배포, 사진 업로드와 사진용 S3는 이번 범위가 아니다. 생성 이미지는 EC2의 Docker 볼륨에 저장한다.

```
브라우저 ──HTTPS──> CloudFront ─┬─ 기본   ──> S3 (비공개, OAC)      프론트 dist
                                └─ /api/* ──> EC2: Caddy ──> API ──> RDS (비공개)
```

**`/api` 처리:** 프론트는 `/api/...`로 호출하고, CloudFront 함수가 `/api`를 떼어 백엔드에 보낸다. `/api/auth/google` → `/auth/google`. 백엔드 코드는 바꾸지 않는다. 같은 도메인이라 CORS 설정도 없다.

**계획 문서와 다른 점:** 비밀값은 Secrets Manager 대신 서버의 `.env`(권한 600)에 둔다. 이미지는 ECR 없이 SSH로 옮긴다. 둘 다 자동 배포 단계에서 바꾼다.

`💰` 표시는 요금이 생길 수 있는 단계다.

## 0. 먼저 정할 것
- AWS 계정, 월 예산, 운영 담당자
- **도메인 하나.** CloudFront에서 EC2까지 HTTPS로 연결하려면 공인 인증서가 필요하고, AWS 기본 주소(`*.amazonaws.com`)에는 발급되지 않는다. `api-origin.<도메인>`만 쓰면 되고, 화면 주소는 CloudFront 기본 주소(`*.cloudfront.net`)로 시작해도 된다.
- 첫 배포는 도메인을 사지 않고 DuckDNS 무료 서브도메인을 API 원본에 썼다. 아래의 `api-origin.<도메인>`은 그 주소로 바꿔 읽는다.

## 1. 계정 준비
1. 루트 계정에 MFA를 켜고, 작업용 IAM 사용자(또는 IAM Identity Center 사용자)를 만들어 그 계정으로 작업한다.
2. Billing → Budgets에서 월 예산과 알림 메일을 설정한다.
3. 콘솔 리전을 **서울**로 바꾼다.

## 2. 네트워크
1. VPC → Create VPC → **VPC and more**: 가용 영역 2, 퍼블릭 서브넷 2, 프라이빗 서브넷 2, NAT gateway **None**, VPC endpoints **None**.
2. 보안 그룹 `dresscode-ec2` (위 VPC)
   - 443: 소스 = 관리형 접두사 목록 `com.amazonaws.global.cloudfront.origin-facing`
   - 80: `0.0.0.0/0` (인증서 발급과 HTTPS 리디렉션용)
   - 22: **내 IP**만
3. 보안 그룹 `dresscode-rds` (위 VPC): 3306, 소스 = `dresscode-ec2` 보안 그룹만

## 3. RDS 💰
1. RDS → Subnet groups: 프라이빗 서브넷 2개로 만든다.
2. Create database → MySQL **9.7.4**, Single-AZ, `db.t4g.micro`, gp3 20GB
   - Public access **No**, 보안 그룹 `dresscode-rds`
   - 마스터 비밀번호는 직접 관리(Self managed)
   - Additional configuration: Initial database name `dresscode`, 자동 백업 7일, 삭제 보호 켜기
   - AWS 무료 플랜 계정은 자동 백업을 7일로 둘 수 없어 첫 배포는 **1일**이다. 하루보다 오래된 상태로 복원하려면 수동 스냅샷이 필요하다.
3. 생성 후 **Endpoint**를 적어 둔다.

콘솔에 9.7.4가 없으면 멈추고 확인한다. 로컬·CI와 다른 버전은 같은 테스트를 통과시킨 뒤 쓴다.

## 4. EC2와 DNS 💰
1. EC2 → Launch: Ubuntu 24.04 LTS **64-bit (Arm)**, `t4g.small`, 키 페어 생성, 2번의 VPC **퍼블릭** 서브넷, 보안 그룹 `dresscode-ec2`, gp3 20GB
2. Elastic IP를 할당해 인스턴스에 연결한다.
3. 도메인 DNS에 `api-origin.<도메인>` **A 레코드 → Elastic IP**를 추가한다.
4. 접속해 Docker를 설치한다.
   ```bash
   ssh -i <키.pem> ubuntu@<Elastic IP>
   sudo apt-get update && sudo apt-get install -y docker.io docker-compose-v2
   mkdir -p ~/dresscode
   ```

## 5. DB 사용자
EC2에서 마스터 계정으로 접속한다. 비밀번호는 입력창에 넣는다.
```bash
sudo docker run --rm -it mysql:9.7.4.1 mysql -h <RDS Endpoint> -u <마스터 사용자> -p --ssl-mode=REQUIRED
```
앱 전용 사용자를 만든다. 비밀번호는 `openssl rand -hex 32`로 만들고 8번 `.env`에도 넣는다.
```sql
CREATE USER 'dresscode'@'%' IDENTIFIED BY '<앱 DB 비밀번호>' REQUIRE SSL;
GRANT ALL PRIVILEGES ON dresscode.* TO 'dresscode'@'%';
```

## 6. CloudFront와 S3 💰
1. S3 버킷 생성(서울). **모든 퍼블릭 액세스 차단** 유지, 정적 웹 호스팅은 켜지 않는다.
2. CloudFront → Functions에서 런타임 `cloudfront-js-2.0`으로 함수 두 개를 만들고 **Publish**한다.
   - `dresscode-api-rewrite`: [`deploy/cloudfront/api-rewrite.js`](../deploy/cloudfront/api-rewrite.js)
   - `dresscode-spa-rewrite`: [`deploy/cloudfront/spa-rewrite.js`](../deploy/cloudfront/spa-rewrite.js)
3. 배포 생성: 요금은 **종량제(Pay as you go)**, **WAF는 끈다**(첫 배포의 선택). 원본 = S3 버킷, **Origin access control** 생성, Default root object `index.html`, Viewer protocol `Redirect HTTP to HTTPS`
4. 원본 추가: `api-origin.<도메인>`, **HTTPS only**, 커스텀 헤더 `X-Origin-Verify` = `openssl rand -hex 32` 결과(8번 `ORIGIN_VERIFY`와 같은 값)
5. 동작(Behaviors)

   | 항목 | 기본 `*` | `/api/*` |
   | --- | --- | --- |
   | 원본 | S3 | api-origin |
   | Viewer protocol policy | Redirect HTTP to HTTPS | **HTTPS Only** |
   | 허용 메서드 | GET, HEAD | GET, HEAD, OPTIONS, PUT, POST, PATCH, DELETE |
   | 캐시 정책 | CachingOptimized | **CachingDisabled** |
   | 원본 요청 정책 | 없음 | **AllViewerExceptHostHeader** |
   | Viewer request 함수 | spa-rewrite | api-rewrite |

   **Custom error responses는 설정하지 않는다.**
6. 버킷 정책: CloudFront가 안내하는 정책을 붙이고, 없는 파일이 403이 아닌 404가 되도록 `ListBucket`을 더한다.
   ```json
   {
     "Version": "2012-10-17",
     "Statement": [{
       "Effect": "Allow",
       "Principal": { "Service": "cloudfront.amazonaws.com" },
       "Action": ["s3:GetObject", "s3:ListBucket"],
       "Resource": ["arn:aws:s3:::<버킷>", "arn:aws:s3:::<버킷>/*"],
       "Condition": { "StringEquals": { "AWS:SourceArn": "arn:aws:cloudfront::<계정 ID>:distribution/<배포 ID>" } }
     }]
   }
   ```

## 7. Google OAuth
Google Cloud Console → 기존 OAuth 클라이언트(프론트 `src/auth/google.js`의 클라이언트 ID)에 추가한다.
- 승인된 리디렉션 URI: `https://<배포 도메인>.cloudfront.net/auth/google/callback`

동의 화면이 '테스트' 상태면 등록한 테스트 사용자만 로그인할 수 있다.

## 8. 백엔드 올리기
내 컴퓨터의 백엔드 저장소(배포할 커밋을 체크아웃한 상태)에서 이미지를 만들어 보낸다.
```bash
TAG=$(git rev-parse --short HEAD)
docker build --platform linux/arm64 -t dresscode-api:$TAG .
docker save dresscode-api:$TAG | gzip | ssh -i <키.pem> ubuntu@<Elastic IP> 'gunzip | sudo docker load'
scp -i <키.pem> deploy/compose.yaml deploy/Caddyfile deploy/.env.example ubuntu@<Elastic IP>:dresscode/
echo $TAG
```
EC2에서 `.env`를 채우고 시작한다.
```bash
cd ~/dresscode
cp .env.example .env && chmod 600 .env && nano .env   # IMAGE_TAG는 위의 TAG
sudo docker compose up -d --no-build
sudo docker compose ps
sudo docker compose logs --tail=100 api
```
- `JWT_SECRET`은 32바이트 이상(`openssl rand -hex 32`).
- `GOOGLE_CLIENT_ID`는 프론트 `src/auth/google.js`의 값과 같아야 한다. 시크릿은 같은 OAuth 클라이언트의 것을 쓴다.
- `OPENAI_API_KEY`는 이 서비스용으로 발급하고 OpenAI 쪽에서 사용 한도를 정한다. 이미지 생성은 요금이 생긴다. 💰
- `PUBLIC_BASE_URL`은 `https://<배포 도메인>.cloudfront.net/api`이다. 생성 이미지 주소가 `<PUBLIC_BASE_URL>/files/designs/...`가 되므로 `/api`를 빼면 화면에서 이미지가 보이지 않는다.
- 첫 시작 때 Flyway가 RDS에 테이블을 만든다. `main`의 마이그레이션만 배포한다.
- 인증서: 443은 CloudFront에서만 열려 있어 Caddy의 `tls-alpn-01` 검증은 실패한다. 첫 배포에서는 이 실패 뒤 80 포트의 `http-01`로 발급됐다. 발급과 갱신을 위해 **80 포트를 닫지 않는다.**
- `docker compose config`는 비밀값을 그대로 출력하므로 화면 공유 중에 쓰지 않는다.

## 9. 프론트 올리기
프론트 저장소의 배포할 커밋에서 `npm ci && npm test && npm run build` 후 `dist/`를 버킷 루트에 올린다. AWS CLI를 쓰면:
```bash
aws s3 sync dist/assets s3://<버킷>/assets --cache-control "public,max-age=31536000,immutable"
aws s3 sync dist s3://<버킷> --exclude "assets/*" --cache-control "no-cache"
```
콘솔로 올려도 된다. 이전 `assets` 파일은 지우지 않는다.

## 10. 확인
| 요청 | 기대 |
| --- | --- |
| `https://<배포 주소>/api/actuator/health` | 200, `{"status":"UP"}` |
| `https://<배포 주소>/api/me/fittings` | 401 JSON (HTML이 아님) |
| `https://<배포 주소>/taste` 새로고침 | 화면 표시 |
| `https://<배포 주소>/no-such.js` | 404 |
| `https://api-origin.<도메인>/actuator/health` 직접 | 내 컴퓨터에서는 연결 안 됨(443은 CloudFront만) |
| 구글 로그인 | 로그인 후 화면 이동 |
| 이미지 생성 1건 (요금 발생) | 작업이 `SUCCEEDED`, `imageUrl`이 `/api/files/designs/...`이고 열림. `api` 컨테이너를 다시 만들어도 열림 |

배포한 백엔드·프론트 커밋 SHA를 기록한다.

## 배포 기록
### 2026-12-13 첫 배포
- 버전: 백엔드 `9238e4c`, 프론트 `2cde23f`
- 화면 주소: https://d3gjpalukp1qiu.cloudfront.net
- 확인: `/api/actuator/health` 200, 비로그인 401, Flyway V1~V5 적용, 인증서 발급, Google 로그인(시크릿 창 포함), 새로고침
- 확인 필요: 없는 정적 파일의 404, API 원본 직접 접속 차단, 백업 복원
- 첫 배포 뒤 `Caddyfile` 로그 필터(`X-Origin-Verify` 삭제)를 서버에 적용했고 health 200을 확인했다(2026-12-14 기록).

| 문서의 계획 | 실제 |
| --- | --- |
| 구매한 도메인의 `api-origin` | DuckDNS 무료 서브도메인 |
| RDS 자동 백업 7일 | 1일 (무료 플랜 제한) |
| CloudFront 요금·WAF 지정 없음 | 종량제, WAF 끔 |
| 인증서 검증 방식 언급 없음 | `tls-alpn-01` 실패(443 제한) 후 `http-01`로 발급 |

### 재배포 `4b21ead` (2026-12-14 기록)
- 버전: 백엔드 `4b21ead` (`IMAGE_TAG=4b21ead`)
- 확인: Flyway `V8` 적용, health, Google 로그인, 이미지 생성, 컨테이너를 다시 만든 뒤 이미지 유지

## 생성 이미지 보관
- 이미지는 EC2의 `api_storage` 볼륨에 있다. 컨테이너를 다시 만들어도 남지만 **RDS 백업에는 들어가지 않고**, 인스턴스(디스크)를 지우면 사라진다.
- `docker compose down -v`와 `docker volume rm`은 이미지를 지운다. 쓰지 않는다.

## 저장 공간 확인
사진(`fittings/`)과 생성 이미지(`designs/`)는 같은 `api_storage` 볼륨에 쌓이고, 이 볼륨은 EC2 디스크를 OS·Docker 이미지·로그와 함께 쓴다. 디스크가 차면 업로드와 이미지 생성이 실패하므로 앱이 여유 공간을 보고 먼저 거절한다.

| 여유 공간 | 사진 업로드 | 이미지 생성 |
| --- | --- | --- |
| 2GB 이상 | 받음 | 받음 |
| 1GB 이상 2GB 미만 | **거절** (`503 MEDIA5031`) | 받음 |
| 1GB 미만 | 거절 | **거절** (작업이 `FAILED`, `errorCode`는 `GENERATION_FAILED`) |

- 사진은 올리려는 파일의 크기를 뺀 뒤에도 2GB가 남아야 받는다. 거절 기준은 `.env`의 `STORAGE_MIN_FREE_PHOTO`(기본 `2GB`)와 `STORAGE_MIN_FREE_GENERATION`(기본 `1GB`)로 바꾸고 API를 다시 만든다.
- **`.env`만 고치면 효과가 없다.** 이 값을 컨테이너에 넘기는 곳이 `compose.yaml`이라, 서버에 있는 예전 `compose.yaml`은 `.env`의 값을 무시하고 기본값(2GB/1GB)으로 동작한다.

**이 기능을 처음 배포할 때** (사전 확인)
1. 운영 서버의 `~/dresscode`에서 `df -h /`로 여유가 2GB를 넘는지 확인한다. 2GB 이하이면 거절 기준을 낮추지 않고 배포하면 배포 직후부터 사진 업로드가 모두 거절된다.
2. 새 `compose.yaml`을 서버에 복사한다. (`.env`보다 먼저. [설정 파일이나 서버 스크립트가 바뀔 때](#설정-파일이나-서버-스크립트가-바뀔-때)) 이 변경이 들어간 병합의 자동 배포는 `CONFIG_MISMATCH`로 실패하며 서버는 그대로다.
3. 기준을 낮춰야 하면 `.env`에 `STORAGE_MIN_FREE_PHOTO`, `STORAGE_MIN_FREE_GENERATION`을 추가한다. 사진 기준은 생성 기준보다 높게 둔다(사진을 먼저 막아 생성이 쓸 공간을 남기기 위해서다).
4. Actions의 Deploy를 다시 실행한다.
- 여유가 거절 기준보다 적으면 앱이 10분마다 WARN 로그를 남긴다. 거절 중인지 확인한다.
  ```bash
  sudo docker compose logs --since 1h api | grep '저장 공간'
  ```
- 이 확인은 `/actuator/health`에 연결하지 않았다. 자동 배포는 health가 `UP`이어야 성공으로 보므로, 여유가 모자랄 때 정리하려고 재배포하는 길을 막지 않기 위해서다.
- 앱은 여유를 읽지 못하면 막지 않는다. 확인을 통과한 뒤 쓰는 도중 디스크가 차는 경우는 드물어 따로 처리하지 않는다. 기존처럼 `500`이고 쓰다 만 파일은 지운다.

**여유와 사용량 확인** (EC2의 `~/dresscode`에서)
```bash
df -h /                                            # EC2 디스크 전체
sudo docker system df                              # 이미지·볼륨·빌드 캐시가 차지하는 크기
sudo docker compose exec api df -h /app/storage    # 앱이 보는 저장 폴더의 여유. 거절 기준과 비교하는 값
sudo docker compose exec api du -sh /app/storage/fittings /app/storage/designs   # 사진, 생성 이미지
```
- `df`는 볼륨이 아니라 디스크 단위로 보인다. 같은 디스크를 쓰므로 `/`와 `/app/storage`의 `Avail`은 거의 같다.
- 공간이 모자라면 먼저 원인을 `docker system df`와 `du`로 가린다. 직전 이미지는 되돌리기에 쓰므로 `docker image prune -a`로 지우지 않는다. `docker compose down -v`, `docker volume rm`도 쓰지 않는다.

## 스키마가 바뀌는 재배포
1. EC2의 `~/dresscode`에서 `sudo docker compose stop api`로 쓰기를 막는다. 배포가 끝날 때까지 API는 중단된다.
2. RDS 수동 스냅샷을 만들고 상태가 **Available**이 될 때까지 기다린다. 💰
   `V8`(디자인 소유자 외래 키)을 처음 적용하기 전에는 주인 없는 디자인이 없는지 RDS에서 확인한다. 0이 아니면 배포를 멈추고 `sudo docker compose start api`로 기존 API를 다시 켠다.
   ```sql
   SELECT COUNT(*) FROM dress_designs d LEFT JOIN users u ON u.user_id = d.user_id
   WHERE d.user_id IS NOT NULL AND u.user_id IS NULL;
   ```
3. 새 `compose.yaml`을 서버에 복사하고 `.env`에 새 값을 채운다. `.env`를 `.env.example`로 덮어쓰지 않는다.
4. 이미지를 보낸 뒤 `IMAGE_TAG`를 바꾸고 `sudo docker compose up -d --no-build`를 실행한다.
5. 로그에서 Flyway 적용 버전을 확인한 뒤 10번 확인을 한다.

마이그레이션이 중간에 실패하면 MySQL은 일부만 적용된 상태로 남을 수 있다. 다시 실행하지 말고, 먼저 `sudo docker compose stop api`로 자동 재시작을 멈춘 뒤 `sudo docker compose logs api`를 저장하고 스냅샷 복원을 검토한다.
복원은 새 RDS 인스턴스가 만들어지므로 `RDS_HOST`를 바꿔야 한다.

## 갱신과 되돌리기
- 갱신: 평소에는 [자동 배포](#자동-배포)를 쓴다. 손으로 할 때는 8번의 이미지 전송 후 `.env`의 `IMAGE_TAG`를 바꾸고 `API_IMAGE=`를 **비운 다음** `sudo docker compose up -d --no-build` (`API_IMAGE`에 값이 있으면 `IMAGE_TAG`는 무시된다)
- `Caddyfile` 변경: 내용만 바뀌면 `up -d`는 Caddy 컨테이너를 다시 만들지 않으므로 복사한 뒤 검증하고 다시 읽힌다. 검증에 실패하면 재로드하지 않는다.
  ```bash
  # 내 컴퓨터의 백엔드 저장소
  scp -i <키.pem> deploy/Caddyfile ubuntu@<Elastic IP>:dresscode/
  # EC2
  cd ~/dresscode
  sudo docker compose exec caddy caddy validate --config /etc/caddy/Caddyfile &&
  sudo docker compose exec caddy caddy reload --config /etc/caddy/Caddyfile
  ```
- 되돌리기: `IMAGE_TAG`를 이전 값으로 바꾸고 같은 명령. **DB 마이그레이션은 되돌아가지 않으므로** 스키마가 바뀐 배포 전에는 RDS 스냅샷을 만든다.

## 자동 배포
`main`에 병합되면 `.github/workflows/deploy.yml`이 검증, 이미지 빌드, ECR 업로드, 서버 배포, health 확인을 차례로 실행한다. **저장소 변수 `DEPLOY_ENABLED`가 `true`일 때만** 동작한다. 배포로 API가 다시 시작되면 생성 중이던 이미지는 `INTERRUPTED`가 된다.

문서만(`docs/`, `*.md`, `context` 서브모듈 포인터. `src/` 안은 제외) 바뀐 병합은 배포를 건너뛴다. 코드 병합 직후 문서가 병합돼도 코드 배포는 그대로 진행되고, 뒤에 **코드** 변경이 있으면 앞선 실행은 멈추고 새 실행이 함께 배포한다. `Run workflow`는 변경 종류와 관계없이 배포한다. `Run workflow`는 `main`에서 실행할 때만 배포한다.

GitHub Actions는 OIDC로 AWS 역할을 받고, 서버에는 전용 SSM 문서(`deploy/cd/ssm-document.json`)로만 명령한다. 이 문서는 서버에 설치한 `deploy.sh`에 이미지 digest, 커밋 SHA, 설정 파일 해시만 넘긴다. SSH와 장기 AWS 키는 쓰지 않는다.

### 서버에서 하는 일
1. 잠금(`blocked`)이 있으면 중단한다.
2. 서버의 `compose.yaml`·`Caddyfile`이 배포하는 커밋과 다르거나 `.env`에 값이 빠졌으면 API를 멈추기 전에 실패한다.
3. 이미지를 받는다.
4. 마이그레이션 파일이 바뀌었으면 API를 멈추고 RDS 수동 스냅샷을 만들어 Available까지 기다린다. 이전 이미지에 표시가 없는 첫 배포는 바뀐 것으로 본다.
5. 기존 컨테이너를 끝낸 뒤 새 컨테이너를 시작한다(API는 한 인스턴스).
6. health를 3분까지 확인한다.

서버 상태는 `/var/lib/dresscode`(`deployed`, `blocked`, 직전 `.env`), 상세 로그는 `/var/log/dresscode`에 root 전용으로 남는다. 저장소가 공개이므로 Actions 로그에는 단계와 결과 코드만 출력한다.

### 처음 한 번 준비
**AWS (서울 리전)**
1. ECR 비공개 저장소 `dresscode-backend`: 태그 변경 불가, 수명 주기는 최근 10개 보관.
2. EC2 인스턴스 역할: 관리형 `AmazonSSMManagedInstanceCore`와 아래 정책.
   ```json
   {"Version": "2012-10-17", "Statement": [
     {"Effect": "Allow", "Action": "ecr:GetAuthorizationToken", "Resource": "*"},
     {"Effect": "Allow", "Action": ["ecr:BatchGetImage", "ecr:GetDownloadUrlForLayer", "ecr:BatchCheckLayerAvailability"],
      "Resource": "arn:aws:ecr:ap-northeast-2:<계정 ID>:repository/dresscode-backend"},
     {"Effect": "Allow", "Action": "rds:CreateDBSnapshot", "Resource": [
       "arn:aws:rds:ap-northeast-2:<계정 ID>:db:dresscode-db",
       "arn:aws:rds:ap-northeast-2:<계정 ID>:snapshot:dresscode-predeploy-*"]},
     {"Effect": "Allow", "Action": "rds:DescribeDBSnapshots", "Resource": "*"}
   ]}
   ```
3. 인스턴스 메타데이터: **IMDSv2 필수, hop limit 1**. 컨테이너가 인스턴스 역할을 쓰지 못하게 한다.
4. IAM OIDC 공급자 `token.actions.githubusercontent.com`(대상 `sts.amazonaws.com`)이 없으면 만든다.
5. 배포 역할의 신뢰 정책. 이 저장소는 `sub`에 불변 ID가 붙는다.
   ```json
   {"Version": "2012-10-17", "Statement": [{
     "Effect": "Allow",
     "Principal": {"Federated": "arn:aws:iam::<계정 ID>:oidc-provider/token.actions.githubusercontent.com"},
     "Action": "sts:AssumeRoleWithWebIdentity",
     "Condition": {"StringEquals": {
       "token.actions.githubusercontent.com:aud": "sts.amazonaws.com",
       "token.actions.githubusercontent.com:sub": "repo:dress-code-team@367300673/backend@1491012177:environment:production"
     }}
   }]}
   ```
6. 배포 역할의 권한.
   ```json
   {"Version": "2012-10-17", "Statement": [
     {"Effect": "Allow", "Action": "ecr:GetAuthorizationToken", "Resource": "*"},
     {"Effect": "Allow", "Action": ["ecr:BatchCheckLayerAvailability", "ecr:BatchGetImage", "ecr:GetDownloadUrlForLayer",
       "ecr:InitiateLayerUpload", "ecr:UploadLayerPart", "ecr:CompleteLayerUpload", "ecr:PutImage", "ecr:DescribeImages"],
      "Resource": "arn:aws:ecr:ap-northeast-2:<계정 ID>:repository/dresscode-backend"},
     {"Effect": "Allow", "Action": "ssm:SendCommand", "Resource": [
       "arn:aws:ssm:ap-northeast-2:<계정 ID>:document/dresscode-deploy",
       "arn:aws:ec2:ap-northeast-2:<계정 ID>:instance/<인스턴스 ID>"]},
     {"Effect": "Allow", "Action": "ssm:GetCommandInvocation", "Resource": "*"}
   ]}
   ```
7. SSM 문서를 만든다(저장소 루트에서).
   ```bash
   aws ssm create-document --region ap-northeast-2 --name dresscode-deploy \
     --document-type Command --document-format JSON --content file://deploy/cd/ssm-document.json
   ```

**서버**
1. SSM Agent가 `3.3.2746.0` 이상인지 확인한다(`snap list amazon-ssm-agent`). 그보다 낮으면 문서의 `interpolationType`이 동작하지 않는다. AWS CLI v2(arm64)를 설치한다.
2. 내 컴퓨터에서 파일을 보낸다.
   ```bash
   scp -i <키.pem> deploy/cd/deploy.sh deploy/cd/deploy.conf.example deploy/compose.yaml deploy/Caddyfile ubuntu@<Elastic IP>:
   ```
3. 서버에서 설치한다. `.env`는 그대로 둔다.
   ```bash
   sudo install -D -o root -g root -m 755 deploy.sh /opt/dresscode/deploy.sh
   sudo install -D -o root -g root -m 600 deploy.conf.example /etc/dresscode/deploy.conf
   sudo nano /etc/dresscode/deploy.conf
   cp compose.yaml Caddyfile dresscode/
   ```

**GitHub (backend 저장소)**
1. environment `production`: 배포 브랜치는 `main`만.
2. environment 변수: `AWS_ROLE_ARN`, `AWS_REGION`(`ap-northeast-2`), `ECR_REPOSITORY`(`<계정 ID>.dkr.ecr.ap-northeast-2.amazonaws.com/dresscode-backend`), `EC2_INSTANCE_ID`, `SSM_DOCUMENT`(`dresscode-deploy`), `SITE_URL`(화면 주소, 끝의 `/` 없이).
3. 위를 모두 확인한 뒤 **저장소 변수** `DEPLOY_ENABLED=true`를 만들고, Actions의 Deploy를 `Run workflow`로 한 번 실행한다. 끄려면 값을 지운다.

### 설정 파일이나 서버 스크립트가 바뀔 때
자동으로 복사하지 않는다. `compose.yaml`·`Caddyfile`이 바뀐 병합은 `CONFIG_MISMATCH`로 실패하므로, 서버에 복사한 뒤(`Caddyfile`은 아래 "갱신과 되돌리기"의 재로드까지) Deploy를 다시 실행한다. `deploy.sh`와 SSM 문서가 바뀌면 위 설치를 다시 한다.

### 자동 배포가 실패했을 때
| `RESULT` | 서버 상태 | 할 일 |
| --- | --- | --- |
| `PULL_FAILED`, `ENV_INVALID`, `CONFIG_MISMATCH`, `IMAGE_WITHOUT_MIGRATION_LABEL`, `NO_RUNNING_API` | 건드리지 않음 | 원인을 고치고 다시 실행 |
| `STOP_FAILED`, `SNAPSHOT_FAILED` | 기존 API를 다시 켬 (`restart_old_failed`가 있으면 직접 확인) | 권한·스냅샷 상태 확인 후 다시 실행 |
| `ROLLED_BACK` | 이전 이미지로 동작 중 | 서버 로그로 원인을 찾아 수정 병합 |
| `ROLLBACK_FAILED` | 확인 필요, 잠금 | 로그 확인 후 수동 복구 |
| `MIGRATION_DEPLOY_FAILED` | **API 중지**, 잠금. 되돌리거나 복원하지 않음 | 아래 절차 |
| `BLOCKED` | 이전 실패의 잠금이 남음 | 복구 후 잠금 해제 |

자동 배포는 이미 떠 있는 서버를 갱신하는 용도다. `api` 컨테이너가 없으면(새 서버, `docker compose down` 뒤) `NO_RUNNING_API`로 끝나므로 먼저 손으로 올린다.

`MIGRATION_DEPLOY_FAILED`이면 `/var/lib/dresscode/blocked`의 로그와 스냅샷 이름을 확인하고, RDS의 `flyway_schema_history`로 어디까지 적용됐는지 본다. 그다음 사람이 정한다.
- DB가 그대로이거나 이전 앱과 호환되면: `.env`의 `API_IMAGE`를 `/var/lib/dresscode/env.previous`의 값으로 되돌리고(값이 없었다면 비우고) `sudo docker compose up -d --no-build`
- DB를 되돌려야 하면: 스냅샷을 새 RDS 인스턴스로 복원하고 `.env`의 `RDS_HOST`, `deploy.conf`의 `RDS_INSTANCE_ID`, 인스턴스 역할의 DB ARN을 바꾼 뒤 이전 이미지를 켠다. 스냅샷 이후의 데이터는 없어진다.

복구를 확인한 뒤 `sudo rm /var/lib/dresscode/blocked`. 배포 전 스냅샷은 자동으로 지우지 않으므로 개수와 요금을 가끔 확인한다. 💰
