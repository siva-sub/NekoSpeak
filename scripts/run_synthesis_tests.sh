#!/bin/bash
# Phase 4: Testing & Polish - Test Execution Script
# Runs all phonemization and synthesis tests with summary output
#
# TEST-04: Voice synthesis end-to-end tests for all 6 languages
#
# Usage:
#   ./scripts/run_synthesis_tests.sh
#
# Prerequisites:
#   - Android device or emulator connected (check with `adb devices`)
#   - TTS models downloaded (tests skip gracefully if missing)
#
# Tests run:
#   - LanguageLatencyTest: 12 tests for all 6 languages
#   - TtsEngineIntegrationTest: 12 synthesis + phonemization tests
#
# Reports generated:
#   - Test report: app/build/reports/androidTests/connected/index.html
#   - Coverage report: app/build/reports/coverage/index.html

set -e

echo "════════════════════════════════════════════════════════════"
echo "NekoSpeak Phase 4: Voice Synthesis Validation"
echo "════════════════════════════════════════════════════════════"
echo ""

# Check for connected device/emulator
echo "Checking for connected devices..."
DEVICES=$(adb devices | grep -v "List of devices" | grep -v "^$" | wc -l)
if [ "$DEVICES" -lt 1 ]; then
    echo "ERROR: No connected devices or emulators found"
    echo "Connect a device or start an emulator before running tests"
    echo ""
    echo "Quick start emulator:"
    echo "  emulator -avd <avd_name> &"
    echo ""
    echo "List available AVDs:"
    echo "  emulator -list-avds"
    exit 1
fi
echo "Found $DEVICES connected device(s)"
echo ""

# Run phonemization latency tests
echo "────────────────────────────────────────────────────────────"
echo "Running phonemization latency tests..."
echo "────────────────────────────────────────────────────────────"
echo "Testing: EN, JA, KO, ZH, VI, HE (<50ms per language)"
echo ""
./gradlew connectedDebugAndroidTest --tests "*LanguageLatencyTest"

# Run integration tests (from Plan 01)
echo ""
echo "────────────────────────────────────────────────────────────"
echo "Running TTS engine integration tests..."
echo "────────────────────────────────────────────────────────────"
echo "Testing: Phonemization + Synthesis for all 6 languages"
echo ""
./gradlew connectedDebugAndroidTest --tests "*TtsEngineIntegrationTest"

# Generate coverage report
echo ""
echo "────────────────────────────────────────────────────────────"
echo "Generating coverage report..."
echo "────────────────────────────────────────────────────────────"
./gradlew testCoverageReport || ./gradlew testCoverage

# Show test results
echo ""
echo "════════════════════════════════════════════════════════════"
echo "TEST SUMMARY"
echo "════════════════════════════════════════════════════════════"

REPORT_DIR="app/build/reports/androidTests/connected"
if [ -f "$REPORT_DIR/index.html" ]; then
    echo ""
    echo "✓ Test report generated:"
    echo "  file://$(pwd)/$REPORT_DIR/index.html"
    echo ""
    echo "  Quick view:"
    echo "    open $REPORT_DIR/index.html  # macOS"
    echo "    xdg-open $REPORT_DIR/index.html  # Linux"
fi

COVERAGE_DIR="app/build/reports/coverage"
if [ -f "$COVERAGE_DIR/index.html" ]; then
    echo ""
    echo "✓ Coverage report generated:"
    echo "  file://$(pwd)/$COVERAGE_DIR/index.html"
    echo ""
    echo "  Quick view:"
    echo "    open $COVERAGE_DIR/index.html  # macOS"
    echo "    xdg-open $COVERAGE_DIR/index.html  # Linux"
fi

XML_REPORT="app/build/reports/jacoco/testCoverageReport/testCoverageReport.xml"
if [ -f "$XML_REPORT" ]; then
    echo ""
    echo "✓ XML coverage report (CI integration):"
    echo "  $(pwd)/$XML_REPORT"
fi

echo ""
echo "════════════════════════════════════════════════════════════"
echo "Phase 4 tests complete"
echo "════════════════════════════════════════════════════════════"
echo ""
echo "Manual testing checklist:"
echo "  [ ] All latency tests passed (<50ms average)"
echo "  [ ] First call tests passed (<500ms for lazy init)"
echo "  [ ] Synthesis tests passed (audio output generated)"
echo "  [ ] Coverage report shows >70% coverage"
echo ""