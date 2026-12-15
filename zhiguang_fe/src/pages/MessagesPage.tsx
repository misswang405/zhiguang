import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import AppLayout from "@/components/layout/AppLayout";
import MainHeader from "@/components/layout/MainHeader";
import { MessageIcon } from "@/components/icons/Icon";
import { useAuth } from "@/context/AuthContext";
import { useChat } from "@/context/ChatContext";
import { chatError, chatService } from "@/services/chatService";
import type { ChatService } from "@/services/chatService";
import type { ChatConversation, ChatMessage } from "@/types/chat";
import { ChatThread, PeerAvatar } from "./ChatThread";
import type { ChatDraft, PendingMessage } from "./ChatThread";
import styles from "./MessagesPage.module.css";

/** 按登录用户隔离私信工作区，切换用户时重置列表、草稿和待发送队列。 */
const MessagesPage = () => {
  const { user, tokens } = useAuth();
  if (!user || !tokens) return null;
  return <MessagesWorkspace key={String(user.id)} userId={String(user.id)} token={tokens.accessToken} />;
};

/** 协调路由中的会话 ID、从用户主页发起的单聊和多会话发送队列。令牌更新时保留当前账号的草稿。 */
function MessagesWorkspace({ userId, token }: { userId: string; token: string }) {
  const api = useMemo(() => chatService(token), [token]);
  const { conversationId } = useParams();
  const [search] = useSearchParams();
  const navigate = useNavigate();
  const peer = search.get("peerUserId");
  const { subscribe, invalidateUnread } = useChat();
  const [items, setItems] = useState<ChatConversation[]>([]);
  const [next, setNext] = useState<string | null>(null);
  const [ready, setReady] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);
  const [listError, setListError] = useState("");
  const [startError, setStartError] = useState("");
  const [startAttempt, setStartAttempt] = useState(0);
  const [drafts, setDrafts] = useState<Record<string, ChatDraft>>({});
  const [outbox, setOutbox] = useState<PendingMessage[]>([]);
  const [lastSent, setLastSent] = useState<ChatMessage | null>(null);
  const listAbort = useRef<AbortController>();
  const moreAbort = useRef<AbortController>();
  // 每次刷新递增版本号。旧请求即使晚到，也不能覆盖新列表及分页游标。
  const generation = useRef(0);
  const loadedPages = useRef(1);
  const listScroll = useRef<HTMLDivElement>(null);
  const lastListTop = useRef(0);
  const inFlight = useRef(new Set<string>());
  const activeAccount = useRef(false);
  const apiRef = useRef<ChatService>(api);
  apiRef.current = api;

  /** 增量通知优先刷新列表头部并按会话 ID 去重。完整同步按已加载页数重新查询，校准排序、未读数和分页位置。 */
  const refreshList = useCallback(async (incremental = false) => {
    const requestNumber = ++generation.current;
    listAbort.current?.abort();
    moreAbort.current?.abort();
    setLoadingMore(false);
    const request = new AbortController();
    listAbort.current = request;
    try {
      const refreshed = new Map<string, ChatConversation>();
      let cursor: string | null = null;
      let pages = 0;
      do {
        const page = await api.list(cursor ?? undefined, request.signal);
        if (request.signal.aborted || requestNumber !== generation.current) return;
        for (const item of page.items) refreshed.set(item.id, item);
        cursor = page.nextCursor;
        pages++;
        // 新消息只改变列表头部，保留后续已加载会话及其分页游标。
        if (incremental && loadedPages.current > 1 && cursor) {
          setItems(current => [
            ...refreshed.values(),
            ...current.filter(item => !refreshed.has(item.id))
          ]);
          setListError("");
          return;
        }
      } while (cursor && pages < loadedPages.current);
      loadedPages.current = pages;
      setItems(Array.from(refreshed.values()));
      setNext(cursor);
      setListError("");
      setReady(true);
    } catch (error) {
      if (!request.signal.aborted && requestNumber === generation.current) {
        setListError(chatError(error, "会话列表加载失败"));
      }
    }
  }, [api]);

  useEffect(() => {
    activeAccount.current = true;
    return () => { activeAccount.current = false; };
  }, []);

  useEffect(() => {
    void refreshList();
    let timer = 0;
    const unsubscribe = subscribe(event => {
      if (event.type === "connected" || event.type === "sync" || event.type === "conversation.updated") {
        clearTimeout(timer);
        timer = window.setTimeout(() => { void refreshList(event.type === "conversation.updated"); }, 100);
      }
    });
    return () => {
      unsubscribe();
      clearTimeout(timer);
      listAbort.current?.abort();
      moreAbort.current?.abort();
    };
  }, [refreshList, subscribe]);

  useEffect(() => {
    // 只有从对端用户入口进入且尚无会话 ID 时才发起创建。成功后用实际会话地址替换临时路由。
    if (!peer || conversationId) return;
    const request = new AbortController();
    setStartError("");
    void api.create(peer, request.signal).then(({ conversation }) => {
      if (!request.signal.aborted) navigate("/messages/" + conversation.id, { replace: true });
    }).catch(error => {
      if (!request.signal.aborted) setStartError(chatError(error, "无法打开会话，请重试"));
    });
    return () => request.abort();
  }, [api, conversationId, navigate, peer, startAttempt]);

  /** 沿服务端游标追加下一页，按会话 ID 合并翻页过程中因新消息而重复出现的记录。 */
  const more = async () => {
    if (!next || loadingMore) return;
    const request = new AbortController();
    moreAbort.current = request;
    setLoadingMore(true);
    try {
      const page = await api.list(next, request.signal);
      if (request.signal.aborted) return;
      loadedPages.current++;
      setItems(current => [...new Map([...current, ...page.items].map(item => [item.id, item])).values()]);
      setNext(page.nextCursor);
      setListError("");
    } catch (error) {
      if (!request.signal.aborted) setListError(chatError(error, "会话列表加载失败"));
    } finally {
      if (!request.signal.aborted) setLoadingMore(false);
    }
  };

  const saveDraft = (id: string, draft: ChatDraft) => setDrafts(state => ({ ...state, [id]: draft }));

  /** 首次发送和手动重试共用这个入口。按 clientMsgId 防止并发重复提交，失败时保留原始内容供重试。 */
  const deliver = async (pending: PendingMessage) => {
    if (inFlight.current.has(pending.clientMsgId)) return;
    inFlight.current.add(pending.clientMsgId);
    setOutbox(state => state.some(item => item.clientMsgId === pending.clientMsgId)
      ? state.map(item => item.clientMsgId === pending.clientMsgId ? { ...item, error: "" } : item)
      : [...state, pending]);
    const sender = apiRef.current;
    try {
      const key = { conversationId: pending.conversationId, clientMsgId: pending.clientMsgId };
      const file = pending.file;
      // 图片先上传再发送。上传期间账号可能退出或令牌可能刷新，提交前复核账号状态并取最新接口实例。
      const result = file
        ? await sender.upload(key.conversationId, key.clientMsgId, file).then(({ mediaId }) => {
            if (!activeAccount.current) return undefined;
            return apiRef.current.send({ ...key, type: "image", mediaId });
          })
        : await sender.send({ ...key, type: "text", content: pending.text });
      if (!activeAccount.current || !result) return;
      setLastSent(result.message);
      setOutbox(state => state.filter(item => item.clientMsgId !== pending.clientMsgId));
      invalidateUnread();
      void refreshList(true);
    } catch (error) {
      if (activeAccount.current) setOutbox(state => state.map(item => item.clientMsgId === pending.clientMsgId
        ? { ...item, error: chatError(error, "发送失败，请重试") } : item));
    } finally {
      inFlight.current.delete(pending.clientMsgId);
    }
  };

  /** 仅在用户新建消息时生成标识。图片与文字分开发送，先发图片时保留文字草稿。 */
  const send = (draft: ChatDraft) => {
    if (!conversationId) return;
    const secureId = globalThis.crypto.randomUUID?.()
      ?? Array.from(globalThis.crypto.getRandomValues(new Uint8Array(16)), byte => byte.toString(16).padStart(2, "0")).join("");
    void deliver({ ...draft, conversationId, clientMsgId: secureId, error: "" });
    saveDraft(conversationId, { text: draft.file ? draft.text : "", file: null });
  };

  // 从会话返回列表时恢复滚动位置，等待通过用户入口创建的会话期间不执行恢复。
  const opening = !!peer && !conversationId;
  useLayoutEffect(() => {
    if (!conversationId && !opening && listScroll.current) listScroll.current.scrollTop = lastListTop.current;
  }, [conversationId, opening, ready]);

  return (
    <AppLayout header={<MainHeader headline="私信" />}>
      <div className={styles.workspace} data-thread-open={!!conversationId || opening}>
        <aside className={styles.sidebar} aria-label="私信会话">
          <h2 className={styles.listTitle}>会话</h2>
          <div className={styles.list} ref={listScroll} onScroll={event => {
            if (!conversationId && !opening) lastListTop.current = event.currentTarget.scrollTop;
          }}>
            {items.map(item => (
              <Link key={item.id} className={styles.contact} to={"/messages/" + item.id}
                    aria-current={item.id === conversationId ? "page" : undefined}>
                <PeerAvatar peer={item.peer} />
                <span className={styles.contactCopy}>
                  <strong>{item.peer.nickname}</strong>
                  <span>{item.lastMessage?.preview}</span>
                </span>
                <span className={styles.contactMeta}>
                  {item.lastMessageAt && <time dateTime={item.lastMessageAt}>{formatDate(item.lastMessageAt)}</time>}
                  {item.unreadCount > 0 && <span className={styles.count} aria-label={item.unreadCount + " 条未读"}>
                    {item.unreadCount > 99 ? "99+" : item.unreadCount}
                  </span>}
                </span>
              </Link>
            ))}
            {listError ? <div className={styles.listNotice} role="status">{listError}
              <button className="ghost-button" onClick={() => { void refreshList(); }}>重试</button>
            </div> : null}
            {!ready && !listError && <p className={styles.listNotice} role="status">正在加载会话…</p>}
            {ready && !items.length && !listError && <div className={styles.listNotice}>暂无私信 <Link to="/">去发现</Link></div>}
            {next && <button className={styles.loadMore} disabled={loadingMore} onClick={() => { void more(); }}>
              {loadingMore ? "正在加载…" : "加载更多会话"}
            </button>}
          </div>
        </aside>
        {conversationId ? (
          <ChatThread key={conversationId} id={conversationId} userId={userId} api={api}
            draft={drafts[conversationId] ?? { text: "", file: null }}
            updateDraft={draft => saveDraft(conversationId, draft)}
            pending={outbox.filter(item => item.conversationId === conversationId)}
            lastSent={lastSent?.conversationId === conversationId ? lastSent : null}
            send={send} retry={item => { void deliver(item); }} onRead={() => { void refreshList(); }} />
        ) : (
          <section className={styles.empty}>
            <MessageIcon width={30} height={30} />
            <h2>{opening ? startError || "正在打开会话…" : items.length ? "选择一个会话" : "暂无私信"}</h2>
            {opening && startError ? <div className={styles.emptyActions}>
              <button className="ghost-button" onClick={() => setStartAttempt(value => value + 1)}>重试</button>
              <Link to="/messages">返回列表</Link>
            </div> : null}
            {!opening && ready && !items.length ? <Link className="ghost-button" to="/">去发现</Link> : null}
          </section>
        )}
      </div>
    </AppLayout>
  );
}

const sameDay = new Intl.DateTimeFormat("zh-CN", { hour: "2-digit", minute: "2-digit", hour12: false });
const previous = new Intl.DateTimeFormat("zh-CN", { month: "numeric", day: "numeric" });
function formatDate(value: string) {
  const date = new Date(value);
  return date.toDateString() === new Date().toDateString() ? sameDay.format(date) : previous.format(date);
}

export default MessagesPage;
