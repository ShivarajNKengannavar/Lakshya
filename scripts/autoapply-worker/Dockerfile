# Lakshya auto-apply worker in watch mode: waits on Lakshya's long poll and fills approved applications within seconds.
# Build from the repository root (the worker shares the browser extension's form filler):
#   docker build -f scripts/autoapply-worker/Dockerfile -t lakshya-worker:local .
# Run (several copies are fine; the queue gives each job to exactly one):
#   docker run --rm --init --shm-size=1g -e LAKSHYA_BACKEND_URL=https://... -e LAKSHYA_WORKER_KEY=lkd_... lakshya-worker:local
#
# Playwright's official image: Chromium plus every system library it needs, Node.js, and a non-root user (pwuser).
# Its version must match playwright-core in package.json.
FROM mcr.microsoft.com/playwright:v1.57.0-noble

WORKDIR /app/scripts/autoapply-worker
COPY scripts/autoapply-worker/package.json scripts/autoapply-worker/package-lock.json ./
RUN npm ci --omit=dev --no-audit --no-fund && npm cache clean --force

# The filler and the list of supported application sites live with the extension; the worker reads them from ../../extension.
COPY extension/autofill.js extension/sites.js /app/extension/
COPY scripts/autoapply-worker/worker.mjs ./

USER pwuser
ENV NODE_ENV=production \
    LAKSHYA_WORKER_WATCH=1
# SIGTERM (docker stop, Kubernetes) finishes the current job, then exits: give it time (compose stop_grace_period,
# Kubernetes terminationGracePeriodSeconds).
STOPSIGNAL SIGTERM
CMD ["node", "worker.mjs", "--watch"]
