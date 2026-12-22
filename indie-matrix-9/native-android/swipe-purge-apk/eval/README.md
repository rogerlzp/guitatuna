# SP-09 离线真实媒体评测基准说明

本目录定义 **SwipePurge v3.2.0** 的冻结评测契约与离线校验入口：

- [`eval_contract.json`](eval_contract.json)：冻结的数据治理规则、模型 SHA-256 契约、最小样本量与发布阈值（**禁止**在测试集上事后调参）。
- [`run_eval.py`](run_eval.py)：
  - `python3 eval/run_eval.py --self-check`：在 CI 中验证契约完整性与模型哈希（安全离线运行）。
  - `python3 eval/run_eval.py --dataset-dir /path/to/external-pack`：接入**仓库外部**脱敏真实样本包与真机导出的 `predictions.json`，逐项判门禁。

> **隐私红线**：严禁将私人相册、身份证、发票或含个人身份信息的文件提交至 Git 仓库或 CI。在提供外部真实数据集并跑出达标报告前，SP-09 保持 `PENDING_DATASET_VALIDATION` 状态。
