// A minimal Nostr relay (NIP-01) for testing PWC REMOTE from a web page on this computer. Test use only:
// unlike a wallet's loopback relay (REMOTE §5.7) it accepts web pages, so any open page could reach it.
// It stores nothing, checks no signature (the PWC peers check them) and listens on 127.0.0.1 only.
// Usage: node relay.mjs [port]   (default 7777)
import { WebSocketServer } from "ws";

const port = Number(process.argv[2] ?? 7777);
const server = new WebSocketServer({ host: "127.0.0.1", port, maxPayload: 1 << 20 });
const subscriptions = new Map(); // socket -> Map(subscriptionId -> filters)

function matches(filter, event) {
  if (filter.ids && !filter.ids.includes(event.id)) return false;
  if (filter.authors && !filter.authors.includes(event.pubkey)) return false;
  if (filter.kinds && !filter.kinds.includes(event.kind)) return false;
  if (filter.since && event.created_at < filter.since) return false;
  if (filter.until && event.created_at > filter.until) return false;
  for (const [key, values] of Object.entries(filter)) {
    if (key.startsWith("#") && !event.tags.some((t) => t[0] === key.slice(1) && values.includes(t[1]))) return false;
  }
  return true;
}

server.on("connection", (socket, request) => {
  console.log(`connected: origin ${request.headers.origin ?? "(none)"}`);
  subscriptions.set(socket, new Map());
  socket.on("close", () => subscriptions.delete(socket));
  socket.on("message", (data) => {
    let message;
    try { message = JSON.parse(data); } catch { return socket.send(JSON.stringify(["NOTICE", "invalid JSON"])); }
    const [type, a, ...rest] = message;
    if (type === "EVENT" && a && typeof a.id === "string") {
      socket.send(JSON.stringify(["OK", a.id, true, ""]));
      for (const [peer, subs] of subscriptions) {
        for (const [id, filters] of subs) {
          if (filters.some((f) => matches(f, a))) peer.send(JSON.stringify(["EVENT", id, a]));
        }
      }
    } else if (type === "REQ" && typeof a === "string") {
      subscriptions.get(socket).set(a, rest);
      socket.send(JSON.stringify(["EOSE", a]));
    } else if (type === "CLOSE" && typeof a === "string") {
      subscriptions.get(socket).delete(a);
    }
  });
});
server.on("listening", () => console.log(`test relay at ws://127.0.0.1:${port}`));
