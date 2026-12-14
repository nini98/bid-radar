# AWS 배포 철수, 로컬 실행으로 전환

- 결정일: 2026-12-13 (방향 결정), 2026-12-14 (리소스 정리, 저장소 정리)
- 상태: 확정

## 결정

bid-radar는 AWS에 배포하지 않고 로컬에서만 실행한다. AWS 리소스는 모두 삭제했고, 배포 관련 코드와 문서는 저장소에서 제거했다.

## 배경

Epic-1 완료 기준에 맞춰 AWS 배포 환경을 구축했다.

- VPC(public/private 서브넷 2개씩), private 서브넷의 EC2(t3.small), NAT Gateway, Interface VPC Endpoint 7개, ECR 리포지토리 3개
- GitHub Actions에서 ECR로 이미지를 push하고, SSM Run Command로 EC2에 배포하는 파이프라인
- 콘솔에서 만든 리소스를 Terraform으로 import해 코드화하고, state를 S3 backend로 이전 (PR #31)

ALB를 만들기 전 단계에서 멈췄기 때문에, 외부 브라우저 접속은 끝내 확인하지 못했다.

## 경과

1. **2026-07-19:** NAT Gateway, EIP, Interface Endpoint 7개를 삭제하고 EC2를 중지했다. 실사용 트래픽이 없는데도 상시 과금(월 약 $47)이 되고 있었기 때문이다.
2. **2026-12-13:** 프로젝트 목표를 "로컬에서 실제로 쓸 수 있는 프로그램으로 완성"으로 다시 정하면서, AWS 배포를 중단하기로 했다.
3. **2026-12-14:** 리소스를 모두 정리했다.
   - ECR 이미지 46개를 삭제했다.
   - `terraform destroy`로 리소스 26개를 삭제했다. 대상은 EC2와 EBS, VPC 일체, ECR, IAM 역할이다.
   - Terraform 밖에 있던 state 버킷 2개, IAM 사용자 2개, 키페어도 삭제했다.

## 저장소에서 제거한 것

`infra/terraform/`, `infra/docker-compose.prod.yml`, `.env.prod.example`, `.github/workflows/deploy.yml`, `docs/bid-radar-aws-infra-summary.md`, `docs/tasks/EPIC-01-docker-deploy.md`, `docs/dev-setup.md`의 AWS/Terraform 절.

삭제한 내용은 git 히스토리에서 볼 수 있다. 이 PR 직전의 `main`을 기준으로 보면 된다.

## 남긴 것

- `backend/Dockerfile`, `frontend/Dockerfile`, `frontend/nginx.conf`: AWS 전용이 아니다. 나중에 로컬에서 전체를 Docker Compose로 띄울 때 재사용할 수 있어서 남겼다.
- `infra/docker-compose.local.yml`: 로컬 PostgreSQL 실행에 쓴다.
- `.github/workflows/backend-test.yml`, `frontend-test.yml`: 테스트용 CI다.

## 영향

- **Epic-1 완료 기준:** "브라우저에서 조회"는 로컬 실행 기준으로 해석한다.
- **Epic-3 첨부파일 저장:** `bid_attachments.s3_key` 컬럼은 S3를 전제로 지은 이름이지만, 아직 파일 다운로드 기능이 구현되지 않아 실제 데이터는 없다. 저장 위치(로컬 경로)와 컬럼 이름은 Epic-3 설계에서 정한다.
