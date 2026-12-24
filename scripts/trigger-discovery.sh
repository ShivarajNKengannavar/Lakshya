#!/bin/sh
set -eu
: "${LAKSHYA_BACKEND_URL:?Set LAKSHYA_BACKEND_URL}"
: "${LAKSHYA_CRON_SECRET:?Set LAKSHYA_CRON_SECRET}"
case "$LAKSHYA_BACKEND_URL" in https://*) ;; *) echo "HTTPS URL required" >&2; exit 1;; esac
curl --fail --silent --show-error --retry 2 --retry-delay 20 --max-time 210 \
  -X POST -H "X-Lakshya-Cron-Key: $LAKSHYA_CRON_SECRET" \
  "${LAKSHYA_BACKEND_URL%/}/api/cron/discover"
