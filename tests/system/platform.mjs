// Stops, starts and inspects the services under test, on Docker Compose (default) or Kubernetes.
//
// Kubernetes mode needs BOTH K8S_CONTEXT and K8S_NAMESPACE. Every kubectl call names them, so a
// disruptive test can never act on whichever cluster happens to be current.
import { execFile } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { promisify } from 'node:util';

const REPO_ROOT = fileURLToPath(new URL('../../', import.meta.url));
const run = promisify(execFile);
const EXEC_OPTIONS = { cwd: REPO_ROOT, maxBuffer: 32 * 1024 * 1024, timeout: 420_000 };
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

const STATEFUL = ['postgres', 'kafka'];
const APPLICATION = ['user-service', 'product-service', 'order-service', 'payment-service', 'api-gateway'];
const ALL = [...STATEFUL, 'redis', ...APPLICATION, 'frontend'];

const { K8S_CONTEXT, K8S_NAMESPACE } = process.env;
if (Boolean(K8S_CONTEXT) !== Boolean(K8S_NAMESPACE)) {
  throw new Error('Set both K8S_CONTEXT and K8S_NAMESPACE to test on Kubernetes, or neither for Compose');
}

async function composeCommand(...args) {
  return (await run('docker', ['compose', ...args], EXEC_OPTIONS)).stdout;
}

async function composeHealthy(service, timeoutMs = 180_000) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const output = (await composeCommand('ps', '--format', 'json', service)).trim();
    const rows = output.startsWith('[')
      ? JSON.parse(output)
      : output.split('\n').filter(Boolean).map((line) => JSON.parse(line));
    if (rows.length > 0 && rows.every((row) => row.Health === 'healthy')) return;
    await sleep(2000);
  }
  throw new Error(`${service} did not become healthy`);
}

const compose = {
  name: 'compose',
  async stop(...services) {
    await composeCommand('stop', ...services);
  },
  async start(...services) {
    await composeCommand('start', ...services);
    for (const service of services) await composeHealthy(service);
  },
  async startAll() {
    await composeCommand('start');
  },
  async recreateAll() {
    await composeCommand('down'); // Volumes are kept: no -v.
    await composeCommand('up', '-d', '--wait', '--wait-timeout', '300');
    for (const service of APPLICATION) await composeHealthy(service);
  },
  kafkaShell(script) {
    return composeCommand('exec', '-T', 'kafka', 'sh', '-c', script);
  },
};

async function kubectl(...args) {
  const target = ['--context', K8S_CONTEXT, '--namespace', K8S_NAMESPACE];
  return (await run(process.env.KUBECTL ?? 'kubectl', [...target, ...args], EXEC_OPTIONS)).stdout;
}

const workload = (service) => `${STATEFUL.includes(service) ? 'statefulset' : 'deployment'}/${service}`;
const selector = (service) => `app.kubernetes.io/name=${service}`;

async function podsGone(service, timeoutMs = 180_000) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    if ((await kubectl('get', 'pods', '-l', selector(service), '-o', 'name')).trim() === '') return;
    await sleep(2000);
  }
  throw new Error(`Pods of ${service} did not stop`);
}

const ready = (service) => kubectl('rollout', 'status', workload(service), '--timeout=400s');

const kubernetes = {
  name: 'kubernetes',
  async stop(...services) {
    for (const service of services) {
      await kubectl('scale', workload(service), '--replicas=0');
      await podsGone(service);
    }
  },
  async start(...services) {
    for (const service of services) await kubectl('scale', workload(service), '--replicas=1');
    for (const service of services) await ready(service);
  },
  async startAll() {
    await this.start(...ALL);
  },
  async recreateAll() {
    // Deletes every pod. PersistentVolumeClaims, and therefore the data, remain.
    await kubectl('delete', 'pods', '-l', 'app.kubernetes.io/part-of=ecommerce', '--wait=true');
    for (const service of ALL) await ready(service);
  },
  kafkaShell(script) {
    return kubectl('exec', 'statefulset/kafka', '--', 'sh', '-c', script);
  },
};

export const platform = K8S_CONTEXT ? kubernetes : compose;
