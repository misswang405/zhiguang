import { useEffect, useLayoutEffect, useRef, useState } from "react";
import type { ChangeEvent, FormEvent } from "react";
import { Link } from "react-router-dom";
import { ArrowLeftIcon } from "@/components/icons/Icon";
import { useChat } from "@/context/ChatContext";
import { ApiError } from "@/services/apiClient";
import { chatError } from "@/services/chatService";
import type { ChatService } from "@/services/chatService";
import type { ChatConversation, ChatMessage, ChatPeer } from "@/types/chat";
import styles from "./MessagesPage.module.css";

/** 草稿由父组件按会话保存。选中图片后可以保留尚未发送的文字。 */
export type ChatDraft = { text: string; file: File | null };
/** 待发送项携带原始客户端标识，失败后再次提交同一条消息时沿用该标识。 */
export type PendingMessage = ChatDraft & { conversationId: string; clientMsgId: string; error: string };

/** 父组件管理草稿和发送队列。当前线程负责历史记录、增量同步、滚动位置及已读上报。 */
type ThreadProps = {
  id: string;
  userId: string;
  api: ChatService;
  draft: ChatDraft;
  updateDraft: (draft: ChatDraft) => void;
  pending: PendingMessage[];
  lastSent: ChatMessage | null;
  send: (draft: ChatDraft) => void;
  retry: (item: PendingMessage) => void;
  onRead: () => void;
};

/** 序号是十进制整数字符串。先比位数，再按字典序比较同长度数字，避免转为 Number 丢失精度。 */
const compare = (a: string | null, b: string | null) => {
  const x = a ?? "0";
  const y = b ?? "0";
  return x.length - y.length || (x === y ? 0 : x < y ? -1 : 1);
};

/** 按服务端消息 ID 合并历史页、发送响应和增量结果，再按会话内序号排序。 */
function merge(current: ChatMessage[], added: ChatMessage[]) {
  const unique = new Map(current.map(message => [message.id, message]));
  for (const message of added) {
    // 较早发出的分页请求可能后返回，已撤回的消息不能被旧内容覆盖。
    if (unique.get(message.id)?.status !== "withdrawn") unique.set(message.id, message);
  }
  return Array.from(unique.values()).sort((a, b) => compare(a.sequence, b.sequence));
}

export function PeerAvatar({ peer }: { peer: ChatPeer }) {
  return <span className={styles.avatar} aria-hidden="true">{peer.avatar
    ? <img src={peer.avatar} alt="" /> : Array.from(peer.nickname)[0] ?? "?"}</span>;
}

/** 展示当前会话。通过 HTTP 拉取完整消息，以实时事件触发补查，减少断线或重复通知造成的展示偏差。 */
export function ChatThread({ id, userId, api, draft, updateDraft, pending, lastSent, send, retry, onRead }: ThreadProps) {
  const { subscribe, connected, invalidateUnread } = useChat();
  const [detail, setDetail] = useState<ChatConversation>();
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [reliableSequence, setReliableSequence] = useState<string | null>(null);
  const [before, setBefore] = useState<string | null>(null);
  const [loaded, setLoaded] = useState(false);
  const [problem, setProblem] = useState("");
  const [unavailable, setUnavailable] = useState(false);
  const [historyError, setHistoryError] = useState("");
  const [loadingHistory, setLoadingHistory] = useState(false);
  const [sendProblem, setSendProblem] = useState("");
  const [atBottom, setAtBottom] = useState(true);
  const [hasNew, setHasNew] = useState(false);
  const [visible, setVisible] = useState(document.visibilityState === "visible");
  const [reload, setReload] = useState(0);
  const [previewId, setPreviewId] = useState<string | null>(null);
  const preview = messages.find(item => item.id === previewId && item.status === "normal");
  const displayed = useRef(messages);
  displayed.current = messages;
  const previousSent = useRef(lastSent);
  const view = useRef<HTMLDivElement>(null);
  const picker = useRef<HTMLInputElement>(null);
  const stick = useRef(true);
  const previousLast = useRef<string>();
  // 只记录连续拉取成功的最后一条消息。单条发送响应可能跨过未收到的消息，不能直接推进此游标。
  const continuousCursor = useRef<string>();
  const historyRequest = useRef<AbortController>();
  const readCallback = useRef(onRead);
  readCallback.current = onRead;

  useEffect(() => {
    const controller = new AbortController();
    setLoadingHistory(false);
    let cursor = continuousCursor.current;
    let busy = false;
    let again = false;
    let checkVisible = false;
    let timer = 0;

    /** 串行执行同步。查询过程中新增的触发合并到下一轮，避免多个响应并发推进同一个游标。 */
    const update = async () => {
      if (controller.signal.aborted) return;
      if (busy) { again = true; return; }
      busy = true;
      try {
        const recheck = checkVisible && cursor !== undefined;
        checkVisible = false;
        const metadata = api.detail(id, controller.signal, cursor === undefined);
        // 首次打开读取最近一页，后续从已确认的消息 ID 向后拉取，直到没有增量页。
        const positions = cursor === undefined
          ? api.messages(id, {}, controller.signal)
          : api.messages(id, { afterMessageId: cursor, limit: 200 }, controller.signal);
        const initial = cursor === undefined;
        const [conversation, first] = await Promise.all([metadata, positions]);
        if (controller.signal.aborted) return;
        setDetail(current => {
          if (current && compare(current.lastReadSequence, conversation.lastReadSequence) > 0) {
            return { ...conversation, lastReadMessageId: current.lastReadMessageId,
              lastReadSequence: current.lastReadSequence, unreadCount: current.unreadCount };
          }
          return conversation;
        });
        if (initial) setBefore(first.nextBeforeMessageId);
        cursor ??= "0";
        continuousCursor.current = cursor;
        let page = first;
        while (true) {
          if (page.items.length) {
            // 固定本轮的消息数组，避免 React 延后执行状态更新时读到下一页的数据。
            const batch = page.items;
            const last = batch[batch.length - 1];
            cursor = last.id;
            continuousCursor.current = cursor;
            setMessages(current => merge(current, batch));
            setReliableSequence(last.sequence);
          }
          if (initial || !page.nextAfterMessageId) break;
          page = await api.messages(id, { afterMessageId: page.nextAfterMessageId, limit: 200 }, controller.signal);
          if (controller.signal.aborted) return;
        }
        // 向后补查无法感知旧序号被撤回。定时同步和重连时额外校验阅读位置所在的一页。
        if (recheck && displayed.current.length) {
          const list = view.current;
          const rows = displayed.current;
          const top = list?.getBoundingClientRect().top ?? 0;
          const firstVisible = stick.current ? -1 : Array.from(list?.querySelectorAll("[data-message-id]") ?? [])
            .findIndex(node => node.getBoundingClientRect().bottom > top);
          const end = firstVisible < 0 ? rows.length : Math.min(firstVisible + 50, rows.length);
          const page = await api.messages(id, { beforeMessageId: rows[end]?.id, limit: 50 }, controller.signal);
          if (controller.signal.aborted) return;
          const known = new Set(rows.map(row => row.id));
          const withdrawn = page.items.filter(item => item.status === "withdrawn" && known.has(item.id));
          if (withdrawn.length) setMessages(current => merge(current, withdrawn));
        }
        setProblem("");
        setUnavailable(false);
        setLoaded(true);
      } catch (error) {
        if (controller.signal.aborted) return;
        if (error instanceof ApiError && error.status === 404) {
          setUnavailable(true);
          setDetail(undefined);
          setMessages([]);
        }
        setProblem(chatError(error, "会话加载失败"));
      } finally {
        busy = false;
        if (again && !controller.signal.aborted) {
          again = false;
          void update();
        }
      }
    };

    // 重连或收到本会话相关的推送时合并短时间内的事件，再向服务端查询。
    const unsubscribe = subscribe(event => {
      if (event.type === "sync" || event.type === "connected"
        || ("conversationId" in event.data && event.data.conversationId === id)) {
        if (event.type === "connected" || event.type === "sync") checkVisible = true;
        clearTimeout(timer);
        timer = window.setTimeout(() => { void update(); }, 80);
      }
    });
    const visibility = () => setVisible(document.visibilityState === "visible");
    document.addEventListener("visibilitychange", visibility);
    void update();
    return () => {
      controller.abort();
      historyRequest.current?.abort();
      clearTimeout(timer);
      unsubscribe();
      document.removeEventListener("visibilitychange", visibility);
    };
  }, [api, id, reload, subscribe]);

  useEffect(() => {
    // 重新进入会话时以服务端历史为准，不重放父组件保存的过期发送回执。
    if (lastSent && previousSent.current !== lastSent) setMessages(current => merge(current, [lastSent]));
    previousSent.current = lastSent;
  }, [lastSent]);

  const last = messages[messages.length - 1];
  const lastId = last?.id;
  const lastSequence = last?.sequence;

  useLayoutEffect(() => {
    const list = view.current;
    if (!list || previousLast.current === lastId) return;
    // 首次打开直接定位到底部。用户上翻阅读时保留当前位置，只提示有新消息。
    const isFirst = previousLast.current === undefined;
    previousLast.current = lastId;
    if (isFirst || (stick.current && visible)) {
      list.scrollTop = list.scrollHeight;
      setAtBottom(true);
    } else {
      setHasNew(true);
    }
  }, [lastId, visible]);

  useLayoutEffect(() => {
    const list = view.current;
    if (list && pending.length && stick.current && visible) list.scrollTop = list.scrollHeight;
  }, [pending.length, visible]);

  // 已读上报要求页面可见、用户位于底部，且末条消息已被连续同步覆盖。下一帧再确认滚动位置。
  const atReadSequence = detail?.lastReadSequence;
  useEffect(() => {
    if (!loaded || !lastId || !lastSequence || !atBottom || !visible || !detail
      || compare(lastSequence, reliableSequence) > 0 || compare(atReadSequence ?? null, lastSequence) >= 0) return;
    const controller = new AbortController();
    const frame = window.requestAnimationFrame(() => {
      const list = view.current;
      if (!list || document.visibilityState !== "visible" || list.scrollHeight - list.scrollTop - list.clientHeight > 24) return;
      void api.read(id, lastId, controller.signal).then(read => {
        if (controller.signal.aborted) return;
        setDetail(current => current && compare(read.lastReadSequence, current.lastReadSequence) >= 0
          ? { ...current, lastReadSequence: read.lastReadSequence, unreadCount: read.unreadCount } : current);
        invalidateUnread();
        readCallback.current();
      }).catch(() => {});
    });
    return () => {
      window.cancelAnimationFrame(frame);
      controller.abort();
    };
  }, [api, atBottom, atReadSequence, detail, id, invalidateUnread, lastId, lastSequence, loaded, reliableSequence, visible]);

  /** 通过最早消息前的游标加载历史。向顶部插入消息后按高度差补偿滚动位置，保持阅读位置稳定。 */
  const openHistory = async () => {
    if (!before || loadingHistory) return;
    const controller = new AbortController();
    historyRequest.current = controller;
    setLoadingHistory(true);
    setHistoryError("");
    try {
      const page = await api.messages(id, { beforeMessageId: before }, controller.signal);
      if (controller.signal.aborted) return;
      const list = view.current;
      const previousHeight = list?.scrollHeight ?? 0;
      const previousTop = list?.scrollTop ?? 0;
      setMessages(current => merge(current, page.items));
      setBefore(page.nextBeforeMessageId);
      requestAnimationFrame(() => {
        if (list && !controller.signal.aborted) list.scrollTop = previousTop + list.scrollHeight - previousHeight;
      });
    } catch (error) {
      if (!controller.signal.aborted) setHistoryError(chatError(error, "历史消息加载失败"));
    } finally {
      if (!controller.signal.aborted) setLoadingHistory(false);
    }
  };

  const monitorScroll = () => {
    const list = view.current;
    if (!list) return;
    const bottom = list.scrollHeight - list.scrollTop - list.clientHeight <= 24;
    stick.current = bottom;
    setAtBottom(bottom);
    if (bottom) setHasNew(false);
    if (list.scrollTop <= 8 && !historyError && !bottom) void openHistory();
  };

  const jump = () => {
    const list = view.current;
    if (list) list.scrollTop = list.scrollHeight;
    stick.current = true;
    setAtBottom(true);
    setHasNew(false);
  };

  const chooseFile = (event: ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    event.target.value = "";
    if (!file) return;
    if (!["image/jpeg", "image/png", "image/webp"].includes(file.type)) {
      setSendProblem("请选择 JPG、PNG 或 WebP 图片");
    } else if (file.size > 10 * 1024 * 1024) {
      setSendProblem("图片不能超过 10 MB");
    } else {
      setSendProblem("");
      updateDraft({ ...draft, file });
    }
  };

  // 按 Unicode 码点统计长度，与后端的文本校验保持一致。
  const tooLong = Array.from(draft.text).length > 2000;
  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!draft.file && (!draft.text.trim() || tooLong)) return;
    jump();
    send(draft);
  };

  if (unavailable) {
    return <section className={styles.empty} role="status"><h2>会话不可用</h2><Link to="/messages">返回列表</Link></section>;
  }

  const latestMine = [...messages].reverse().find(message => message.senderId === userId);
  return (
    <section className={styles.thread} aria-label={detail ? "与" + detail.peer.nickname + "的会话" : "私信对话"}>
      <header className={styles.threadHeader}>
        <Link className={styles.back} to="/messages" aria-label="返回会话列表"><ArrowLeftIcon width={23} height={23} /></Link>
        {detail && <PeerAvatar peer={detail.peer} />}
        <div className={styles.identity}>
          <h2>{detail?.peer.nickname ?? "私信"}</h2>
          {!connected && <span role="status">连接中断，正在重连</span>}
        </div>
      </header>
      {problem && <div className={styles.inlineError} role="status">{problem}<button type="button" className="ghost-button"
        onClick={() => { setReload(value => value + 1); setLoadingHistory(false); }}>重试</button></div>}
      <div className={styles.timeline} ref={view} onScroll={monitorScroll} role="log" aria-label="会话消息" aria-live="off">
        {!loaded && !problem && <p className={styles.timelineNotice}>正在加载消息…</p>}
        {before && <button className={styles.history} disabled={loadingHistory} onClick={() => { void openHistory(); }}>
          {loadingHistory ? "正在加载历史…" : historyError ? historyError + "，点击重试" : "查看更早的消息"}
        </button>}
        {loaded && !messages.length && !pending.length && <p className={styles.timelineNotice}>发条消息开始交流</p>}
        {messages.map((message, index) => {
          const mine = message.senderId === userId;
          const previous = messages[index - 1];
          const showTime = !previous || Date.parse(message.createdAt) - Date.parse(previous.createdAt) > 5 * 60_000;
          if (message.status === "withdrawn") {
            return <div key={message.id} data-message-id={message.id} className={styles.timelineNotice}>
              {mine ? "你撤回了一条消息" : "对方撤回了一条消息"}
            </div>;
          }
          return <div key={message.id} data-message-id={message.id}>
            {showTime && <time className={styles.timestamp} dateTime={message.createdAt}>{formatTime(message.createdAt)}</time>}
            <div className={styles.message} data-mine={mine}>
              {message.type === "image"
                ? <PrivateImage api={api} message={message} variant="thumbnail" open={() => setPreviewId(message.id)} />
                : <p className={styles.bubble}>{message.content}</p>}
              {mine && latestMine?.id === message.id && (
                <span className={styles.receipt}>
                  {compare(detail?.peerLastReadSequence ?? null, message.sequence) >= 0 ? "已读" : "已发送"}
                </span>
              )}
            </div>
          </div>;
        })}
        {pending.filter(item => !messages.some(message => message.senderId === userId && message.clientMsgId === item.clientMsgId))
          .map(item => <div className={styles.message} data-mine="true" key={item.clientMsgId}>
            <p className={styles.bubble}>{item.file ? "[图片] " + item.file.name : item.text}</p>
            {item.error ? <span className={styles.failed}>{item.error} <button type="button" onClick={() => retry(item)}>重试</button></span>
              : <span className={styles.receipt}>发送中…</span>}
          </div>)}
      </div>
      {hasNew && <button type="button" className={styles.jump} onClick={jump}>有新消息 ↓</button>}
      {detail && <form className={styles.composer} onSubmit={submit}>
        {draft.file && <DraftImage file={draft.file} remove={() => updateDraft({ ...draft, file: null })} />}
        <label className={styles.label} htmlFor="chat-message-input">消息内容</label>
        <textarea id="chat-message-input" placeholder="写一条消息…" rows={2} value={draft.text}
                  aria-invalid={tooLong} onChange={event => updateDraft({ ...draft, text: event.target.value })} />
        <div className={styles.composeActions}>
          <input ref={picker} className={styles.label} type="file" accept="image/jpeg,image/png,image/webp" onChange={chooseFile} tabIndex={-1} />
          <button className="ghost-button" type="button" onClick={() => picker.current?.click()}>添加图片</button>
          <span role="status" className={styles.composeError}>{sendProblem || (tooLong ? "文字最多 2,000 字" : "")}</span>
          <button className="primary-button" type="submit" disabled={!draft.file && (!draft.text.trim() || tooLong)}>发送</button>
        </div>
      </form>}
      {preview && <ImageDialog api={api} message={preview} close={() => setPreviewId(null)} />}
    </section>
  );
}

/** 通过带身份凭证的接口获取图片。组件切换图片或卸载时取消请求并释放临时对象地址。 */
function PrivateImage({ api, message, variant, open }: {
  api: ChatService; message: ChatMessage; variant: "thumbnail" | "original"; open?: () => void;
}) {
  const [url, setUrl] = useState<string>();
  const [failed, setFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    let objectUrl: string | undefined;
    setUrl(undefined);
    setFailed(false);
    void api.image(message.conversationId, message.id, variant, controller.signal).then(blob => {
      if (controller.signal.aborted) return;
      objectUrl = URL.createObjectURL(blob);
      setUrl(objectUrl);
    }).catch(() => { if (!controller.signal.aborted) setFailed(true); });
    return () => {
      controller.abort();
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [api, attempt, message.conversationId, message.id, variant]);
  if (failed) return <button className={styles.history} onClick={() => setAttempt(value => value + 1)}>图片加载失败，重试</button>;
  if (!url) return <span className={styles.imageLoading}>正在加载图片…</span>;
  const img = <img src={url} alt="私信图片" onError={() => setFailed(true)} />;
  return open ? <button type="button" onClick={open} className={styles.image} aria-label="查看原图">{img}</button> : img;
}

/** 打开预览时才请求原图，列表中仅加载缩略图。 */
function ImageDialog({ api, message, close }: { api: ChatService; message: ChatMessage; close: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const element = dialog.current;
    element?.showModal();
    return () => { element?.close(); };
  }, []);
  return <dialog ref={dialog} className={styles.dialog} aria-label="私信图片预览" onCancel={close}>
    <button autoFocus type="button" className="ghost-button" onClick={close}>关闭</button>
    <PrivateImage api={api} message={message} variant="original" />
  </dialog>;
}

/** 直接预览用户选中的本地文件，更换或移除草稿时回收对象地址。 */
function DraftImage({ file, remove }: { file: File; remove: () => void }) {
  const [url, setUrl] = useState<string>();
  useEffect(() => {
    const next = URL.createObjectURL(file);
    setUrl(next);
    return () => URL.revokeObjectURL(next);
  }, [file]);
  return <div className={styles.draftImage}>{url && <img src={url} alt="" />}
    <span>{file.name}</span><button className="ghost-button" type="button" onClick={remove}>移除</button>
  </div>;
}

const dateTime = new Intl.DateTimeFormat("zh-CN", { month: "numeric", day: "numeric", hour: "2-digit", minute: "2-digit" });
function formatTime(value: string) { return dateTime.format(new Date(value)); }
