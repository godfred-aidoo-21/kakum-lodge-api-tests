#!/usr/bin/env bash
# Runs a command, retrying it with a growing pause if it fails.
#
# Used for the pipeline steps that download from Maven Central, which sometimes answers
# "429 Too Many Requests" to GitHub's shared runners. A real build error fails every attempt,
# so it still fails the pipeline, just a little later.
#
# Usage: retry.sh <attempts> <command> [arguments...]

set -uo pipefail

attempts="$1"
shift

for ((attempt = 1; attempt <= attempts; attempt++)); do
    if "$@"; then
        exit 0
    fi
    if ((attempt < attempts)); then
        pause=$((attempt * 30))
        echo "::warning::Attempt $attempt of $attempts failed: $*. Retrying in ${pause}s (Maven Central may be rate-limiting)."
        sleep "$pause"
    fi
done

echo "::error::Failed after $attempts attempts: $*"
exit 1
