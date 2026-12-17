#!/bin/sh
set -eu
: "${JOBPILOT_BACKEND_URL:?Set JOBPILOT_BACKEND_URL}"
: "${JOBPILOT_CRON_SECRET:?Set JOBPILOT_CRON_SECRET}"
case "$JOBPILOT_BACKEND_URL" in https://*) ;; *) echo "HTTPS URL required" >&2; exit 1;; esac
curl --fail --silent --show-error --retry 2 --retry-delay 20 --max-time 210 \
  -X POST -H "X-JobPilot-Cron-Key: $JOBPILOT_CRON_SECRET" \
  "${JOBPILOT_BACKEND_URL%/}/api/cron/discover"
