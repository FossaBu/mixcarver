const D = Deno, write = new TextEncoder(), read = new TextDecoder(), from = D.stdin.readable.getReader(), to = D.stdout, later = setTimeout, leave = D.exit;
const send = line => { const b = write.encode(line + "\n"); for (let i = 0; i < b.length;) i += to.writeSync(b.subarray(i)); };
const find = String.prototype.indexOf, h = host(send, later);
addEventListener("unhandledrejection", e => e.preventDefault()); // such as a page that failed before the plugin came to look at it
let begun = false, kept = "";
for (;;) {
  const r = await from.read();
  if (r.done) leave(0);
  kept += read.decode(r.value, { stream: true });
  for (let i; (i = find.call(kept, "\n")) >= 0; kept = kept.slice(i + 1)) {
    const line = kept.slice(0, i);
    if (begun) h.receive(line); else { begun = true; const m = JSON.parse(line); h.begin(m.code, m.call, m.arg); }
  }
}
