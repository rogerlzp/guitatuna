# SP-09 离线真实媒体评测与真机验收工具链

本目录定义 **SwipePurge v3.2.0** 的冻结评测契约、离线校验工具与真机验收清单：

- [`eval_contract.json`](eval_contract.json)：冻结的数据治理规则、模型 SHA-256 契约、最小样本量与发布阈值（**禁止**在测试集上事后调参）。
- [`run_eval.py`](run_eval.py)：
  - `python3 eval/run_eval.py --self-check`：在 CI 中验证契约完整性、模型哈希，以及 9 项负例自检（含 `git_commit` 非法格式、提交不匹配与未绑定 `expected_git_commit` 拒绝）。
  - `python3 eval/run_eval.py --dataset-dir /ext/pack --expected-git-commit <sha> [--expected-manifest-sha256 <hex>]`：强校验 `manifest_sha256`、`expected_git_commit` 严格匹配、`tune/test` 分割、分类样本下限、`sample_id` 一一对应及模型/嵌入/契约版本溯源。
- [`build_manifest.py`](build_manifest.py)：
  - `python3 eval/build_manifest.py --self-check`：在 CI 中执行去标识化复制→生成 `manifest.json`→填充模板→调用 `run_eval.py` 的完整端到端自检。
  - `python3 eval/build_manifest.py --anonymize-from /ext/raw --dataset-dir /ext/clean-pack --expected-git-commit <sha> --init-predictions-template`：将仓库外部原始样本脱敏复制并生成标准 `manifest.json` 与 `predictions.template.json`。
- [`device_validation.sh`](device_validation.sh) 与 [`DEVICE_VALIDATION_CHECKLIST.md`](DEVICE_VALIDATION_CHECKLIST.md)：真机预检、APK 安装与零网络权限核查、Room v7 DB 检查、性能/温控快照及 Android 14 权限/回收站 E2E 验收脚本与清单。

> **隐私红线**：严禁将私人相册、身份证、发票或含个人身份信息的文件提交至 Git 仓库或 CI。在真机验收与外部真实数据集跑出达标报告前，继续保持 `PENDING_DEVICE_VALIDATION` 与 `PENDING_DATASET_VALIDATION`。
