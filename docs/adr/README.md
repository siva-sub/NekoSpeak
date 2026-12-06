# Architecture decisions

Read the linked records before changing model runtimes or lifecycle behavior.
Historical experiments are evidence for those configurations, not universal
performance claims.

| ADR | Status / scope |
|---|---|
| [001 — NNAPI](ADR-001-nnapi-execution-provider.md) | Rejected for tested ONNX exports; dynamic shapes/op coverage caused failures. |
| [002 — QNN](ADR-002-qnn-execution-provider.md) | Not pursued for existing exports; custom builds/fixed shapes required. |
| [003 — eBook/M4B removal](ADR-003-removal-of-ebook-reader-and-m4b-export-pipeline.md) | Keep the product focused on system/on-device TTS; avoid unbounded audio buffering. |
| [004 — acceleration investigation](ADR-004-gpu-npu-acceleration-investigation.md) | Pocket-TTS experiment reverted; scoped follow-up in 006, historical results retained. |
| [005 — ARMv7 SIGBUS](ADR-005-sigbus-fix-armv7-int8-models.md) | Accepted ONNX loading mitigation; preserve existing ABI behavior. |
| [006 — additive backends](ADR-006-additive-model-backends.md) | Accepted implementation plan, not a release declaration. Six new bundles, family-owned Kotlin pipelines and device gates; existing engines unchanged. |

Execution status: [task list](../../TASKLIST.md) and
[model integration plan](../MODEL_INTEGRATION_PLAN.md).
