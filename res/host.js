// Runs one call of one plugin. Everything but plain JavaScript is taken away first, so a plugin can only ask the app for things.
// The same file is used on every system. What is different there is in the part that starts it: how lines are sent and read.
function host(send, later) {
  const G = globalThis, text = JSON.stringify, parse = JSON.parse, Later = later;
  const kinds = [function () {}, async function () {}, function* () {}, async function* () {}].map(f => Object.getPrototypeOf(f));
  const Make = kinds[0].constructor;
  const waiting = new Map();
  let last = 0;
  const ask = m => new Promise((yes, no) => { waiting.set(++last, [yes, no]); m.ask = last; send(text(m)); });
  const faults = [TypeError, ReferenceError, SyntaxError, RangeError];
  const fail = e => send(text({ fail: ((faults.some(k => e instanceof k) ? "The plugin has a fault: " : "") + String(e && e.message || e || "The plugin gave no reason.")).slice(0, 500) }));
  const keep = new Set(("Object Function Array Number parseFloat parseInt Infinity NaN undefined Boolean String Symbol Date Promise RegExp Error AggregateError EvalError RangeError ReferenceError " +
    "SyntaxError TypeError URIError globalThis JSON Math ArrayBuffer Uint8Array Int8Array Uint16Array Int16Array Uint32Array Int32Array Float32Array Float64Array DataView Map BigInt Set WeakMap WeakSet " +
    "Proxy Reflect decodeURI decodeURIComponent encodeURI encodeURIComponent isFinite isNaN").split(" "));
  const named = { amp: "&", lt: "<", gt: ">", quot: '"', apos: "'", nbsp: " ", ndash: "–", mdash: "—", lsquo: "‘", rsquo: "’", ldquo: "“", rdquo: "”", hellip: "…", middot: "·", bull: "•", eacute: "é", egrave: "è",
    ecirc: "ê", aacute: "á", agrave: "à", acirc: "â", iacute: "í", oacute: "ó", ograve: "ò", ocirc: "ô", uacute: "ú", ccedil: "ç", ntilde: "ñ", auml: "ä", euml: "ë", iuml: "ï", ouml: "ö", uuml: "ü", szlig: "ß", aring: "å", oslash: "ø", aelig: "æ" };

  /** What a plugin can use besides plain JavaScript. */
  const tools = {
    async get(url, options) {
      const o = options || {}, m = { get: String(url), method: o.method ? String(o.method) : o.form || o.body !== undefined ? "POST" : "GET", headers: {} };
      for (const k of Object.keys(o.headers || {})) m.headers[k] = String(o.headers[k]);
      if (o.form) {
        m.body = Object.keys(o.form).map(k => encodeURIComponent(k) + "=" + encodeURIComponent(o.form[k])).join("&");
        if (!Object.keys(m.headers).some(k => k.toLowerCase() === "content-type")) m.headers["Content-Type"] = "application/x-www-form-urlencoded; charset=UTF-8";
      } else if (o.body !== undefined) m.body = typeof o.body === "string" ? o.body : text(o.body);
      if (o.any) m.any = true;
      const r = await ask(m);
      return { status: r.status, url: r.url, headers: r.headers, text: r.text, json: () => parse(r.text) };
    },
    /** Today's date there, such as 2026-10-14. */
    today: zone => ask({ today: String(zone || "") }).then(r => r.text),
    /** The date some days later, or earlier. */
    day: (date, days) => new Date(Date.parse(date + "T00:00:00Z") + (days || 0) * 86400000).toISOString().slice(0, 10),
    wait: ms => new Promise(f => Later(f, Math.min(10000, Number(ms) || 0))),
    /** HTML as plain text. */
    plain: html => String(html == null ? "" : html).replace(/<(script|style)\b[\s\S]*?<\/\1>/gi, "").replace(/<br\s*\/?>|<\/(p|div|li|h\d)>/gi, "\n").replace(/<[^>]*>/g, "")
      .replace(/&(#x[0-9a-f]{1,6}|#\d{1,7}|[a-z]{2,8});/gi, (all, e) => {
        if (e[0] !== "#") return named[e] || named[e.toLowerCase()] || all;
        const n = e[1] === "x" || e[1] === "X" ? parseInt(e.slice(2), 16) : parseInt(e.slice(1), 10);
        return n > 0 && n <= 0x10ffff ? String.fromCodePoint(n) : all;
      }).replace(/[ \t\u00a0]+/g, " ").replace(/\s*\n\s*/g, "\n").trim(),
    /** Shows a list that isn't complete yet. */
    soon: list => { send(text({ soon: list })); },
    log: (...a) => { send(text({ log: a.map(x => typeof x === "string" ? x : text(x)).join(" ").slice(0, 2000) })); },
  };

  return {
    begin(code, call, arg) {
      try {
        for (const k of Reflect.ownKeys(G)) if (typeof k === "string" && !keep.has(k)) delete G[k];
        for (const k of Reflect.ownKeys(G)) if (typeof k === "string" && !keep.has(k)) {
          Object.defineProperty(G, k, { value: undefined, writable: false, configurable: false });
          if (G[k] !== undefined) throw new Error("Can't be locked: " + k);
        }
        delete G.Function;
        const names = Object.keys(tools);
        const made = new Make(...names, '"use strict";' + code + "\n;return {shows: typeof shows === 'function' ? shows : null, list: typeof list === 'function' ? list : null, episode: typeof episode === 'function' ? episode : null};");
        for (const p of kinds) { // or new code could be made from text
          delete p.constructor;
          Object.defineProperty(p, "constructor", { value: undefined, writable: false, configurable: false });
          if ((function () {}).constructor) throw new Error("Can't be locked: constructor");
        }
        const f = made(...names.map(n => tools[n]))[call];
        if (!f) throw new Error("This plugin has no function called " + call + ".");
        Promise.resolve().then(() => f(arg)).then(v => send(text({ done: v === undefined ? null : v }))).catch(fail);
      } catch (e) { fail(e); }
    },
    receive(line) {
      const m = parse(line), w = waiting.get(m.ask);
      if (!w) return;
      waiting.delete(m.ask);
      if (m.error) w[1](new Error(m.error)); else w[0](m);
    },
  };
}
