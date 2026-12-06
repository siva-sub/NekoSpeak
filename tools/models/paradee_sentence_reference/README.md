# Paradee sentence reference

The Python reference produces independent phoneme, token and graph fixtures. The production engine uses the shared app frontend; the former isolated `app_process` compiler harness does not represent it.

With the current debug app and test APK installed, `bash tools/models/paradee_sentence_reference/run-device.sh -s SERIAL` runs the on-device fixture checks. The test starts in an empty model directory and extracts the pinned graph from the APK. `RegisteredEngineDeviceTest` checks production factory and preview/reader endpoints separately.
