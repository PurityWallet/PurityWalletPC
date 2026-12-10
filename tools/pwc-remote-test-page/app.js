import { Invitation, resume } from "./pwc-client.js";

const $ = (id) => document.getElementById(id);
const TERMINAL = ["completed", "rejected", "expired", "canceled", "cancelled", "failed"];

// Test page only: localStorage is readable by any script of this origin.
const storage = {
  async get(key) { return localStorage.getItem(key) ?? undefined; },
  async set(key, value) { localStorage.setItem(key, value); },
  async delete(key) { localStorage.removeItem(key); },
};

let pairing;
let invitation;

function log(label, value) {
  const line = `[${new Date().toLocaleTimeString()}] ${label}` +
    (value === undefined ? "" : `\n${typeof value === "string" ? value : JSON.stringify(value, null, 2)}`);
  $("log").textContent += line + "\n\n";
  $("log").scrollTop = $("log").scrollHeight;
}

function logError(label, e) {
  log(`${label} failed`, { name: e?.name, code: e?.code, message: e?.message, details: e?.details });
}

function show(id, visible) {
  $(id).classList.toggle("hidden", !visible);
}

function showPairing() {
  show("pairForm", !pairing && !invitation);
  show("invite", !!invitation && !$("compare").dataset.waiting);
  show("pairedActions", !!pairing);
  show("useBox", !!pairing);
  $("status").textContent = pairing
    ? `Paired with ${pairing.provider.name} ${pairing.provider.version} (${pairing.provider.id}), client_id ${pairing.clientId}`
    : invitation ? "Waiting for the wallet…" : "Not paired";
}

function usePairing(p) {
  pairing = p;
  pairing.onEvent((event) => log("Event", event));
  showPairing();
}

async function waitForAnswer() {
  try {
    const comparison = await invitation.answer();
    $("compare").dataset.waiting = "1";
    $("sas").textContent = comparison.sas;
    show("invite", false);
    show("compare", true);
    log("The wallet answered: compare the code", comparison.sas);
    const same = await new Promise((resolve) => {
      $("sasSame").onclick = () => resolve(true);
      $("sasDiff").onclick = () => resolve(false);
    });
    show("compare", false);
    delete $("compare").dataset.waiting;
    invitation = undefined;
    usePairing(await comparison.confirm(same));
    log("Paired");
  } catch (e) {
    show("compare", false);
    delete $("compare").dataset.waiting;
    invitation?.close();
    invitation = undefined;
    showPairing();
    logError("Pairing", e);
  }
}

async function call(method, params = {}) {
  log(`→ ${method}`, params);
  try {
    const result = await pairing.request(method, params);
    log(`← ${method}`, result);
    return result;
  } catch (e) {
    logError(method, e);
    throw e;
  }
}

async function untilDone(op) {
  const deadline = Date.now() + 10 * 60_000;
  while (!TERMINAL.includes(op.state) && Date.now() < deadline) {
    await new Promise((r) => setTimeout(r, 1000));
    op = await pairing.request("operation.get", { operation_id: op.operation_id });
  }
  log(`Operation ${op.operation_id}: ${op.state}`, op.result ?? op.error);
  return op;
}

$("startPair").onclick = async () => {
  try {
    invitation = await Invitation.start(storage, { name: $("name").value, relays: [$("relay").value.trim()] });
    $("uri").textContent = invitation.uri;
    showPairing();
    log("Pairing link", invitation.uri);
    waitForAnswer();
  } catch (e) {
    invitation = undefined;
    showPairing();
    logError("Start pairing", e);
  }
};
$("copyUri").onclick = () => navigator.clipboard.writeText($("uri").textContent).then(() => log("Link copied"));
$("cancelPair").onclick = () => invitation?.close();

$("ping").onclick = async () => {
  try { await pairing.ping(); log("ping succeeded"); } catch (e) { logError("ping", e); }
};
$("unpair").onclick = async () => {
  try { await pairing.unpair(); log("Unpaired"); } catch (e) { logError("Unpair", e); }
  pairing = undefined;
  showPairing();
};
$("forget").onclick = () => {
  pairing?.close();
  pairing = undefined;
  for (const key of Object.keys(localStorage).filter((k) => k.startsWith("pwc/"))) {
    localStorage.removeItem(key);
  }
  log("Forgot the saved pairing. An ordinary REMOTE pairing ends when the wallet restarts: forget it and pair again");
  showPairing();
};

for (const button of document.querySelectorAll("[data-call]")) {
  button.onclick = () => call(button.dataset.call).catch(() => {});
}

$("requestPermissions").onclick = async () => {
  const scopes = [...document.querySelectorAll(".scope:checked")].map((c) => c.value);
  try {
    const op = await call("session.requestPermissions", { scopes, idempotency_key: crypto.randomUUID() });
    log("Approve the permission request in the wallet");
    await untilDone(op);
  } catch {}
};

$("readWallets").onclick = async () => {
  $("account").innerHTML = "";
  try {
    const { wallets } = await call("wallet.list");
    for (const wallet of wallets) {
      if (!wallet.account_ids.length) continue;
      const { accounts } = await call("account.list", { wallet_id: wallet.wallet_id });
      for (const account of accounts) {
        await call("account.getBalance", { account_id: account.account_id }).catch(() => {});
        const address = await call("address.getReceiveAddress", { account_id: account.account_id })
          .then((r) => r.address).catch(() => undefined);
        if (address && account.methods.includes("message.sign")) {
          const option = new Option(`${wallet.display_name} / ${account.display_name} / ${address}`,
            JSON.stringify({ account_id: account.account_id, address }));
          $("account").add(option);
          if (!account.script_types.includes("p2wpkh") && $("account").options.length === 1) $("format").value = "legacy";
        }
      }
    }
    if (!$("account").options.length) log("No account can sign messages: messages:sign and addresses:read are needed");
  } catch {}
};

$("signMessage").onclick = async () => {
  if (!$("account").value) return log("Read the wallets first and choose an account that can sign");
  const { account_id, address } = JSON.parse($("account").value);
  try {
    const op = await call("message.sign", { account_id, address, message: $("message").value,
      format: $("format").value, idempotency_key: crypto.randomUUID() });
    log("Approve the message signature in the wallet");
    await untilDone(op);
  } catch {}
};

$("callAny").onclick = async () => {
  let params;
  try { params = JSON.parse($("params").value || "{}"); } catch (e) { return log("The params are not valid JSON", e.message); }
  call($("method").value.trim(), params).then((r) => r?.operation_id && r.state && untilDone(r)).catch(() => {});
};

const saved = await resume(storage);
if (saved.pairings[0]) {
  usePairing(saved.pairings[0]);
  log("Resumed the saved pairing", { provider: saved.pairings[0].provider });
} else if (saved.invitations[0]) {
  invitation = saved.invitations[0];
  $("uri").textContent = invitation.uri;
  showPairing();
  waitForAnswer();
} else {
  showPairing();
}
