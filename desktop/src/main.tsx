import { useState, useRef, useEffect } from "react";
import { createRoot } from "react-dom/client";
import { Leaf, LockKeyhole, MonitorSmartphone, Moon, Sun } from "lucide-react";
import { AttachmentInfo, Book } from "./model";
import { Workspace } from "./Workspace";
import "./style.css";

export const Brand = () => (
  <strong className="brand">
    <Leaf size={25} aria-hidden="true" />
    <span>Mint</span>
  </strong>
);
export type Commit = (action: object) => Promise<boolean>;
const pause = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));
function App() {
  const [dark, theme] = useState(
    matchMedia("(prefers-color-scheme:dark)").matches,
  );
  const [book, setBook] = useState<Book | null>(null);
  const [code, setCode] = useState(""),
    [waiting, wait] = useState(""),
    [msg, message] = useState(""),
    [busy, block] = useState(false);
  const token = useRef(""),
    epoch = useRef(0),
    beat = useRef(0),
    pending = useRef(""),
    writing = useRef(false);
  const [locked, lockScreen] = useState(false);
  const mode = (
    <button
      type="button"
      aria-label="Toggle theme"
      aria-pressed={dark}
      title={dark ? "Switch to light mode" : "Switch to dark mode"}
      onClick={() => theme(!dark)}
    >
      {dark ? <Sun aria-hidden="true" /> : <Moon aria-hidden="true" />}
    </button>
  );
  function lock(reason: string) {
    epoch.current++;
    token.current = "";
    writing.current = false;
    block(false);
    setBook(null);
    setCode("");
    wait("");
    lockScreen(true);
    message(reason);
  }
  async function send(
    url: string,
    key = token.current,
    headers: Record<string, string> = {},
    body?: string,
  ) {
    const res = await fetch(url, {
      method: "POST",
      cache: "no-store",
      credentials: "omit",
      headers: { Authorization: "Bearer " + key, ...headers },
      body,
      signal: AbortSignal.timeout(15000),
    });
    if (!res.ok) {
      if (res.status === 403 && key && key === token.current)
        lock("Session ended. Approve a new connection on your phone.");
      if (res.status >= 500) throw new TypeError("Unconfirmed");
      throw Error(await res.text());
    }
    return res.text();
  }
  async function refresh(key: string, watch = false) {
    const data: Book = JSON.parse(
      await send(watch ? "/v1/watch" : "/v1/book", key),
    );
    if (key && key === token.current)
      setBook((before) =>
        before && before.sequence > data.sequence ? before : data,
      );
  }
  async function listen(key: string) {
    try {
      const response = await fetch("/events", {
        method: "POST",
        headers: { Authorization: "Bearer " + key },
        cache: "no-store",
      });
      if (!response.ok) throw Error();
      const reader = response.body!.getReader(),
        decoder = new TextDecoder();
      let buffer = "";
      while (token.current === key) {
        const chunk = await reader.read();
        if (chunk.done || token.current !== key) break;
        beat.current = Date.now();
        buffer += decoder.decode(chunk.value, { stream: true });
        const packets = buffer.split("\n\n");
        buffer = packets.pop()!;
        if (packets.some((p) => p.startsWith("data:")))
          await refresh(key, true);
      }
    } catch {
    } finally {
      if (token.current === key)
        lock("Connection interrupted. Unlock your phone to reconnect.");
    }
  }
  useEffect(() => {
    function check() {
      if (token.current && Date.now() - beat.current > 6000)
        lock("Connection timed out.");
    }
    const timer = setInterval(check, 750);
    const hide = () => lock("Session paused.");
    addEventListener("pagehide", hide);
    document.addEventListener("visibilitychange", check);
    return () => {
      clearInterval(timer);
      removeEventListener("pagehide", hide);
      document.removeEventListener("visibilitychange", check);
    };
  }, []);
  async function pair() {
    const ticket = ++epoch.current;
    wait("Requesting access…");
    message("");
    try {
      const request = await send("/pair", "", { "X-Code": code });
      if (ticket !== epoch.current) return;
      setCode("");
      wait("Match " + request.slice(-6) + " and approve on your phone.");
      for (let i = 0; i < 120; i++) {
        await pause(500);
        if (ticket !== epoch.current) return;
        const key = await send("/approval", request);
        if (ticket !== epoch.current) return;
        if (key === "waiting") continue;
        token.current = key;
        beat.current = Date.now();
        await refresh(key);
        if (ticket !== epoch.current) return;
        wait("");
        lockScreen(false);
        void listen(key);
        if (pending.current) {
          const result = await send("/v1/receipt", key, {
            "X-Operation": pending.current,
          });
          if (ticket !== epoch.current) return;
          message(
            result === "committed"
              ? "Previous save confirmed."
              : "No receipt found here. Review the ledger before retrying.",
          );
          pending.current = "";
        }
        return;
      }
      throw Error();
    } catch {
      if (ticket === epoch.current)
        lock("Request expired or denied. Get a new invitation.");
    }
  }
  const commit: Commit = async (action) => {
    if (writing.current || !token.current) return false;
    const key = token.current;
    const operation = crypto.randomUUID();
    writing.current = true;
    block(true);
    message("");
    pending.current = operation;
    try {
      await send(
        "/v1/commit",
        key,
        { "Content-Type": "application/json" },
        JSON.stringify({ ...action, operation }),
      );
      await refresh(key);
      if (key !== token.current) return false;
      pending.current = "";
      message("Saved on phone");
      return true;
    } catch (e) {
      if (key !== token.current) return false;
      if (e instanceof TypeError || e instanceof DOMException) {
        lock("Save unconfirmed. Reconnect to check the receipt.");
        return false;
      }
      pending.current = "";
      message((e as Error).message);
      try {
        await refresh(key);
      } catch {
        lock("Reconnect to refresh your ledger.");
      }
      return false;
    } finally {
      if (key === token.current) {
        block(false);
        writing.current = false;
      }
    }
  };
  return (
    <div className={dark ? "app dark" : "app"}>
      {book ? (
        <Workspace
          report={(body) =>
            send(
              "/v1/report",
              token.current,
              { "Content-Type": "application/json" },
              JSON.stringify(body),
            )
          }
          split={(body) =>
            send(
              "/v1/split",
              token.current,
              { "Content-Type": "application/json" },
              JSON.stringify(body),
            )
          }
          backup={async (file?: File) => {
            const key = token.current;
            if (!key || (file && file.size > 33554432)) throw Error();
            const response = await fetch(file ? "/v1/restore" : "/v1/backup", {
              method: "POST",
              headers: {
                Authorization: "Bearer " + key,
                "Content-Type": "application/octet-stream",
              },
              credentials: "omit",
              cache: "no-store",
              body: file,
              signal: AbortSignal.timeout(60000),
            });
            if (!response.ok) throw Error();
            const data = await response.blob();
            if (token.current !== key) throw Error();
            if (!file) {
              const url = URL.createObjectURL(data);
              const anchor = document.createElement("a");
              anchor.href = url;
              anchor.download =
                "Mint-" + new Date().toISOString().slice(0, 10) + ".mint";
              anchor.click();
              setTimeout(() => URL.revokeObjectURL(url), 30000);
            }
          }}
          migration={(body) =>
            send(
              "/v1/import",
              token.current,
              { "Content-Type": "application/json" },
              JSON.stringify(body),
            )
          }
          preview={(body) =>
            send(
              "/v1/budgets",
              token.current,
              { "Content-Type": "application/json" },
              JSON.stringify(body),
            )
          }
          bulkPreview={(body) =>
            send(
              "/v1/bulk-preview",
              token.current,
              { "Content-Type": "application/json" },
              JSON.stringify(body),
            )
          }
          uploadAttachment={async (
            file: File,
            draftKey: string,
            signal?: AbortSignal,
          ): Promise<AttachmentInfo> => {
            const key = token.current;
            if (!key) throw Error("Session ended.");
            if (file.size < 1 || file.size > 4 * 1024 * 1024) {
              throw Error("Attachment must be 1 byte to 4 MiB.");
            }
            const res = await fetch("/v1/attachments/upload", {
              method: "POST",
              cache: "no-store",
              credentials: "omit",
              headers: {
                Authorization: "Bearer " + key,
                "Content-Type": file.type || "application/octet-stream",
                "X-Draft-Key": draftKey,
                "X-File-Name": encodeURIComponent(file.name),
              },
              body: file,
              signal,
            });
            if (!res.ok) {
              if (res.status === 403 && key === token.current)
                lock("Session ended. Approve a new connection on your phone.");
              throw Error((await res.text()) || "Upload failed.");
            }
            return JSON.parse(await res.text()) as AttachmentInfo;
          }}
          downloadAttachment={async (
            id: string,
            entryId?: string,
            draftKey?: string,
          ): Promise<Blob> => {
            const key = token.current;
            if (!key) throw Error("Session ended.");
            const res = await fetch("/v1/attachments/download", {
              method: "POST",
              cache: "no-store",
              credentials: "omit",
              headers: {
                Authorization: "Bearer " + key,
                "Content-Type": "application/json",
              },
              body: JSON.stringify({ id, entryId: entryId || null, draftKey: draftKey || null }),
              signal: AbortSignal.timeout(30000),
            });
            if (!res.ok) {
              if (res.status === 403 && key === token.current)
                lock("Session ended. Approve a new connection on your phone.");
              throw Error((await res.text()) || "Download failed.");
            }
            return res.blob();
          }}
          discardAttachment={async (id: string, draftKey: string) => {
            const key = token.current;
            if (!key) return;
            await send(
              "/v1/attachments/discard",
              key,
              { "Content-Type": "application/json" },
              JSON.stringify({ id, draftKey }),
            ).catch(() => {});
          }}
          b={book}
          commit={commit}
          busy={busy}
          notice={msg}
          message={message}
          mode={mode}
          end={() => {
            void send("/end").catch(() => {});
            lock("Session ended.");
          }}
        />
      ) : (
        <main className="gate">
          <header>
            <Brand />
            {mode}
          </header>
          <form
            className="connect"
            aria-busy={!!waiting}
            onSubmit={(e) => {
              e.preventDefault();
              if (!waiting) void pair();
            }}
          >
            <div className="crest" aria-hidden="true">
              {locked ? <LockKeyhole /> : <MonitorSmartphone />}
            </div>
            <h1>{locked ? "Session paused" : "Connect to Mint"}</h1>
            <p aria-live="polite">
              {waiting ||
                (locked
                  ? "Your ledger is hidden. Open More → PC Manager on your phone and enter a new invitation code to reconnect."
                  : "Open More → PC Manager on your phone. Enter the invitation code here.")}
            </p>
            {waiting ? (
              <div className="connect-waiting">
                <div className="connect-status-box" role="status" aria-live="polite">
                  <strong>Waiting for phone approval</strong>
                  <small>Verify the 6-character code on Android before approving.</small>
                </div>
                <button type="button" onClick={() => lock("Request cancelled.")}>
                  Cancel
                </button>
              </div>
            ) : (
              <>
                <label className="sr-only" htmlFor="mint-invite-code">
                  Invitation code
                </label>
                <input
                  id="mint-invite-code"
                  autoFocus
                  aria-label="Invitation code"
                  aria-describedby="mint-invite-hint"
                  autoComplete="off"
                  inputMode="numeric"
                  placeholder="00000000"
                  required
                  pattern="[0-9]{8}"
                  maxLength={8}
                  value={code}
                  onChange={(e) => setCode(e.target.value.replace(/\D/g, ""))}
                />
                <small id="mint-invite-hint">
                  Enter the 8-digit invitation code shown on your phone.
                </small>
                <button type="submit" className="primary" disabled={code.length !== 8}>
                  Request access
                </button>
              </>
            )}
            {msg && (
              <p className="connect-notice" role="status" aria-live="polite">
                {msg}
              </p>
            )}
            <small>Private network · Encrypted connection</small>
          </form>
        </main>
      )}
    </div>
  );
}
createRoot(document.getElementById("root")!).render(<App />);
