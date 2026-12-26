# Lakshya on Kubernetes

The backend runs as 2 replicas and the auto-apply workers as a Deployment that can scale on queue depth. Why this is
safe with several replicas (SKIP LOCKED claims, LISTEN/NOTIFY wake-ups, advisory locks for scheduled jobs) is explained
in [docs/QUEUE.md](../docs/QUEUE.md).

```
k8s/
  base/                 namespace, config, backend (2 replicas) + service, workers
  overlays/local/       base + in-cluster PostgreSQL + secrets from secrets.env (kind / minikube)
  overlays/autoscale/   local + KEDA: workers follow the queue (1 to 5)
```

## Try it on your computer with kind

You need Docker, [kind](https://kind.sigs.k8s.io/) and kubectl. Allow Docker about 6 GB of memory.

```bash
# 1. A cluster and the two images, built from this repository
kind create cluster --name lakshya
docker build -t lakshya:local .
docker build -f scripts/autoapply-worker/Dockerfile -t lakshya-worker:local .
kind load docker-image lakshya:local lakshya-worker:local --name lakshya

# 2. Secrets (secrets.env is git-ignored): set a database password and an access key of 32+ characters
cp k8s/overlays/local/secrets.env.example k8s/overlays/local/secrets.env
#    edit k8s/overlays/local/secrets.env

# 3. Deploy and open it
kubectl apply -k k8s/overlays/local
kubectl -n lakshya rollout status deploy/lakshya-backend
kubectl -n lakshya port-forward svc/lakshya-backend 8080:80
#    open http://localhost:8080 and sign in with the access key

# 4. Give the workers a key: Settings, Connected devices, type "Browser extension", Create key.
#    Put it in secrets.env as LAKSHYA_WORKER_KEY, then:
kubectl apply -k k8s/overlays/local
kubectl -n lakshya rollout restart deploy/lakshya-worker
```

Settings > Auto-apply queue now lists the worker pods as "waiting for work". Approve a job on a supported site and one
of them picks it up within seconds.

## Autoscaling on queue depth (KEDA)

```bash
helm repo add kedacore https://kedacore.github.io/charts
helm install keda kedacore/keda -n keda --create-namespace
kubectl apply -k k8s/overlays/autoscale
kubectl -n lakshya get scaledobject,hpa
```

KEDA counts the applications that are due now or being filled and keeps about one worker per application, between 1
and 5. Scale-down waits for 5 quiet minutes and removes at most one worker a minute; each stopping worker finishes its
current application first.

## Notes

- **Real deployments:** use a managed PostgreSQL and put its address in `JDBC_DATABASE_URL` (drop `postgres.yaml`), push
  the images to your registry and change `images:` in `base/kustomization.yaml`, and put the backend behind an Ingress
  with TLS. Block `/actuator/prometheus` at the Ingress if the cluster is reachable from the internet.
- **Metrics:** pods carry `prometheus.io/scrape` annotations; the queue metrics are listed in docs/QUEUE.md.
- **Secrets** come only from `secrets.env` (never committed). Rotate the worker key from Settings > Connected devices.
