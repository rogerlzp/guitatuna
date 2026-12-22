# SP-09 离线真实媒体评测与真机验收工具链

本目录定义 **SwipePurge v3.2.0** 的冻结评测契约、离线校验工具与真机验收清单：

- [`eval_contract.json`](eval_contract.json)：冻结的数据治理规则、模型 SHA-256 契约、最小样本量与发布阈值（**禁止**在测试集上事后调参）。
- [`build_manifest.py`](build_manifest.py)：
  - `python3 eval/build_manifest.py --self-check`：在 CI 中验证禁止仓库内路径、PII 文件名拦截、默认置 `PENDING_MANUAL_CONTENT_AUDIT`、未通过内容脱敏审计被 `run_eval.py` 拒绝，以及附加合法审计证明后的完整 round-trip 校验。
  - `--sanitize-filenames-from /ext/raw --dataset-dir /ext/staged-pack`：**仅做文件名编号重命名与去文件系统时间戳复制（`shutil.copyfile`），不会清除照片/视频内容中的 EXIF/GPS、人脸、证件文字、手机号或声音，也不等于媒体内容脱敏。**
  - `--content-audit-file /ext/content_audit.json`：只有提供独立、可审计的内容脱敏验收证明（显式声明 `status="VERIFIED_NO_PII"`、`exif_gps_stripped=true`、`media_metadata_stripped=true`、`visual_and_audio_pii_reviewed=true` 及 `reviewer`/`audit_date`/`method`）后，`manifest.json` 才会标记为已核验；未提供时一律保持 `PENDING_MANUAL_CONTENT_AUDIT`。
- [`run_eval.py`](run_eval.py)：
  - `python3 eval/run_eval.py --self-check`：在 CI 中验证契约完整性、模型哈希及 **16 项完整性自检**（1 正例 + 15 负例，含 `content_deidentification` 未核验、样本文件篡改、文件缺失、符号链接逃逸、路径穿越与重复 `rel_path` 拒绝）。
  - `python3 eval/run_eval.py --dataset-dir /ext/pack --expected-git-commit <sha> [--expected-manifest-sha256 <hex>]`：逐样本核验 `rel_path` 安全性（禁止路径越界、符号链接及重复映射）、文件存在性与真实 SHA-256 一致性，并强校验内容脱敏证明、`manifest_sha256`、`expected_git_commit`、`tune/test` 分割、分类样本下限、`sample_id` 一一对应及模型/嵌入/契约版本溯源。
- [`device_validation.sh`](device_validation.sh) 与 [`DEVICE_VALIDATION_CHECKLIST.md`](DEVICE_VALIDATION_CHECKLIST.md)：真机预检、APK 安装与零网络权限核查、Room v7 DB 检查、性能/温控快照及 Android 14 权限/回收站 E2E 验收脚本与清单。

> **隐私红线**：严禁将私人相册、身份证、发票或含个人身份信息的文件提交至 Git 仓库或 CI。在真机验收与外部真实数据集跑出达标报告前，继续保持 `PENDING_DEVICE_VALIDATION` 与 `PENDING_DATASET_VALIDATION`。
