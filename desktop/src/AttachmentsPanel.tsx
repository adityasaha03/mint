import { useEffect, useRef, useState } from "react";
import { Download, Eye, Paperclip, RefreshCw, Trash2, Upload, X } from "lucide-react";
import { AttachmentInfo } from "./model";

export const ALLOWED_ATTACHMENT_ACCEPT =
  "image/jpeg,image/png,image/webp,application/pdf,text/plain,.jpg,.jpeg,.png,.webp,.pdf,.txt";
const MAX_ATTACHMENTS = 5;
const MAX_FILE_BYTES = 4 * 1024 * 1024;

function formatBytes(n: number): string {
  if (n < 1024) return `${n} B`;
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`;
  return `${(n / (1024 * 1024)).toFixed(2)} MB`;
}

export interface AttachmentsPanelProps {
  draftKey: string;
  entryId: string;
  items: AttachmentInfo[];
  disabled: boolean;
  onUpload: (
    file: File,
    draftKey: string,
    signal?: AbortSignal,
  ) => Promise<AttachmentInfo>;
  onDownload: (id: string, entryId?: string, draftKey?: string) => Promise<Blob>;
  onDiscard: (id: string, draftKey: string) => Promise<void>;
  onChange: (next: AttachmentInfo[], stagedAdded?: string, stagedRemoved?: string) => void;
  onStatus: (msg: string) => void;
}

export function AttachmentsPanel({
  draftKey,
  entryId,
  items,
  disabled,
  onUpload,
  onDownload,
  onDiscard,
  onChange,
  onStatus,
}: AttachmentsPanelProps) {
  const [dragging, setDragging] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [error, setError] = useState("");
  const [preview, setPreview] = useState<{
    info: AttachmentInfo;
    url?: string;
    text?: string;
  } | null>(null);
  const abortRef = useRef<AbortController | null>(null);
  const activeKeyRef = useRef(draftKey);
  const replaceInputRef = useRef<HTMLInputElement>(null);
  const [replacingId, setReplacingId] = useState<string | null>(null);

  useEffect(() => {
    activeKeyRef.current = draftKey;
    abortRef.current?.abort();
    abortRef.current = null;
    setUploading(false);
    setError("");
    setReplacingId(null);
    setPreview((prev) => {
      if (prev?.url) URL.revokeObjectURL(prev.url);
      return null;
    });
  }, [draftKey]);

  useEffect(() => {
    return () => {
      abortRef.current?.abort();
      if (preview?.url) URL.revokeObjectURL(preview.url);
    };
  }, [preview]);

  async function handleFile(file: File, replaceId?: string) {
    if (disabled || uploading) return;
    if (!replaceId && items.length >= MAX_ATTACHMENTS) {
      setError(`At most ${MAX_ATTACHMENTS} attachments per entry.`);
      return;
    }
    if (file.size < 1 || file.size > MAX_FILE_BYTES) {
      setError("File must be between 1 byte and 4 MiB.");
      return;
    }
    const targetKey = draftKey;
    const controller = new AbortController();
    abortRef.current = controller;
    setUploading(true);
    setError("");
    try {
      const uploaded = await onUpload(file, targetKey, controller.signal);
      if (activeKeyRef.current !== targetKey) {
        void onDiscard(uploaded.id, targetKey);
        return;
      }
      if (replaceId) {
        const next = items.map((item) => (item.id === replaceId ? uploaded : item));
        onChange(next, uploaded.id, replaceId);
        onStatus(`Replaced attachment with ${uploaded.name}. Save changes to apply.`);
      } else {
        onChange([...items, uploaded], uploaded.id);
        onStatus(`Uploaded ${uploaded.name}. Save changes to attach.`);
      }
    } catch (e) {
      if (controller.signal.aborted) {
        setError("Upload cancelled.");
      } else {
        setError((e as Error).message || "Upload failed. Original attachment preserved.");
      }
    } finally {
      if (abortRef.current === controller) {
        abortRef.current = null;
        setUploading(false);
        setReplacingId(null);
      }
    }
  }

  async function openPreview(info: AttachmentInfo) {
    setError("");
    try {
      const blob = await onDownload(info.id, entryId || undefined, draftKey);
      if (activeKeyRef.current !== draftKey) return;
      if (info.mediaType === "text/plain") {
        const text = await blob.text();
        setPreview((prev) => {
          if (prev?.url) URL.revokeObjectURL(prev.url);
          return { info, text };
        });
      } else {
        const url = URL.createObjectURL(blob);
        setPreview((prev) => {
          if (prev?.url) URL.revokeObjectURL(prev.url);
          return { info, url };
        });
      }
    } catch (e) {
      setError((e as Error).message || "Could not load attachment preview.");
    }
  }

  async function triggerDownload(info: AttachmentInfo) {
    setError("");
    try {
      const blob = await onDownload(info.id, entryId || undefined, draftKey);
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = info.name;
      a.click();
      setTimeout(() => URL.revokeObjectURL(url), 15000);
    } catch (e) {
      setError((e as Error).message || "Could not download attachment.");
    }
  }

  return (
    <div className="attachments-box">
      <div className="attachments-head">
        <span>
          <Paperclip size={14} aria-hidden="true" /> Attachments ({items.length}/
          {MAX_ATTACHMENTS})
        </span>
      </div>
      <div
        className={"dropzone" + (dragging ? " dropzone-active" : "")}
        onDragOver={(e) => {
          e.preventDefault();
          if (!disabled && !uploading) setDragging(true);
        }}
        onDragLeave={() => setDragging(false)}
        onDrop={(e) => {
          e.preventDefault();
          setDragging(false);
          const file = e.dataTransfer?.files?.[0];
          if (file) void handleFile(file);
        }}
      >
        <label className="file attachment-picker">
          <Upload size={14} aria-hidden="true" />
          <span>{uploading ? "Uploading…" : "Choose or drop receipt"}</span>
          <input
            type="file"
            aria-label="Upload attachment"
            accept={ALLOWED_ATTACHMENT_ACCEPT}
            disabled={disabled || uploading || items.length >= MAX_ATTACHMENTS}
            onChange={(e) => {
              const file = e.target.files?.[0];
              if (file) void handleFile(file);
              e.target.value = "";
            }}
          />
        </label>
        {uploading && (
          <button
            type="button"
            onClick={() => abortRef.current?.abort()}
          >
            Cancel upload
          </button>
        )}
        <small>PNG, JPEG, WebP, PDF, or TXT · up to 4 MiB each</small>
      </div>
      <input
        ref={replaceInputRef}
        type="file"
        className="sr-only"
        aria-label="Replace attachment file"
        accept={ALLOWED_ATTACHMENT_ACCEPT}
        disabled={disabled || uploading}
        onChange={(e) => {
          const file = e.target.files?.[0];
          const targetId = replacingId;
          if (file && targetId) void handleFile(file, targetId);
          e.target.value = "";
        }}
      />
      {error && (
        <div className="warning" role="alert">
          {error}
        </div>
      )}
      {items.length > 0 && (
        <ul className="attachment-list">
          {items.map((att) => (
            <li key={att.id} className="attachment-item">
              <div className="attachment-meta">
                <strong title={att.name}>{att.name}</strong>
                <small>
                  {formatBytes(att.size)} · {att.mediaType}
                </small>
              </div>
              <div className="attachment-actions">
                <button
                  type="button"
                  aria-label={`Preview ${att.name}`}
                  title="Preview"
                  disabled={disabled}
                  onClick={() => void openPreview(att)}
                >
                  <Eye size={14} aria-hidden="true" />
                </button>
                <button
                  type="button"
                  aria-label={`Download ${att.name}`}
                  title="Download"
                  disabled={disabled}
                  onClick={() => void triggerDownload(att)}
                >
                  <Download size={14} aria-hidden="true" />
                </button>
                <button
                  type="button"
                  aria-label={`Replace ${att.name}`}
                  title="Replace"
                  disabled={disabled || uploading}
                  onClick={() => {
                    setReplacingId(att.id);
                    replaceInputRef.current?.click();
                  }}
                >
                  <RefreshCw size={14} aria-hidden="true" />
                </button>
                <button
                  type="button"
                  aria-label={`Remove ${att.name}`}
                  title="Remove"
                  disabled={disabled || uploading}
                  onClick={() => {
                    onChange(
                      items.filter((x) => x.id !== att.id),
                      undefined,
                      att.id,
                    );
                    if (preview?.info.id === att.id) {
                      if (preview.url) URL.revokeObjectURL(preview.url);
                      setPreview(null);
                    }
                  }}
                >
                  <Trash2 size={14} aria-hidden="true" />
                </button>
              </div>
            </li>
          ))}
        </ul>
      )}
      {preview && (
        <div
          className="attachment-preview"
          role="region"
          aria-label={`Preview of ${preview.info.name}`}
        >
          <div className="attachment-preview-bar">
            <strong>{preview.info.name}</strong>
            <button
              type="button"
              aria-label="Close preview"
              onClick={() => {
                if (preview.url) URL.revokeObjectURL(preview.url);
                setPreview(null);
              }}
            >
              <X size={14} aria-hidden="true" />
            </button>
          </div>
          {preview.text !== undefined ? (
            <pre className="attachment-preview-text">{preview.text}</pre>
          ) : preview.info.mediaType.startsWith("image/") && preview.url ? (
            <img
              src={preview.url}
              alt={preview.info.name}
              className="attachment-preview-img"
            />
          ) : preview.url ? (
            <iframe
              src={preview.url}
              title={preview.info.name}
              className="attachment-preview-frame"
            />
          ) : null}
        </div>
      )}
    </div>
  );
}
