#!/usr/bin/env bash
# Run at the repository root. No host home, network, credentials or writable project mount.
set -eu
d=$(realpath "${1:?model directory}"); v=$(realpath "${2:?venv directory}"); out=$(realpath "${3:?dedicated empty output directory}"); shift 3
exec bwrap --unshare-all --die-with-parent --clearenv --setenv OPENBLAS_NUM_THREADS 1 --ro-bind /usr /usr --symlink usr/lib /lib --symlink usr/lib /lib64 --dev /dev --proc /proc --tmpfs /tmp --ro-bind "$PWD/tools/models" /repo/tools/models --ro-bind "$PWD/app/src/androidTest/assets/engine_vectors/nanoedge" /repo/app/src/androidTest/assets/engine_vectors/nanoedge --ro-bind "$d" /model --ro-bind "$v" /venv --bind "$out" /out /venv/bin/python -IB /repo/tools/models/nanoedge_reference/run.py /model "$@"
