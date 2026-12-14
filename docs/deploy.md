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

## 생성 이미지 보관
- 이미지는 EC2의 `api_storage` 볼륨에 있다. 컨테이너를 다시 만들어도 남지만 **RDS 백업에는 들어가지 않고**, 인스턴스(디스크)를 지우면 사라진다.
- `docker compose down -v`와 `docker volume rm`은 이미지를 지운다. 쓰지 않는다.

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
- 갱신: 8번의 이미지 전송 후 `.env`의 `IMAGE_TAG`를 바꾸고 `sudo docker compose up -d --no-build`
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
