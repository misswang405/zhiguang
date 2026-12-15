import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from "react";
import type { ReactNode } from "react";
import { useAuth } from "@/context/AuthContext";
import { ApiError } from "@/services/apiClient";
import { chatService } from "@/services/chatService";
import type { ChatFrame } from "@/types/chat";

/** sync 是客户端发出的补查信号，用于恢复网络或重新进入前台时校准本地状态。 */
type LiveEvent = ChatFrame | { type: "sync" };
type Listener = (event: LiveEvent) => void;
type ChatSession = {
  unread: number;
  connected: boolean;
  subscribe: (listener: Listener) => () => void;
  invalidateUnread: () => void;
};
const ChatContext = createContext<ChatSession>({
  unread: 0, connected: false, subscribe: () => () => undefined, invalidateUnread: () => undefined
});

/** 登录状态确认后才启动私信连接。以用户 ID 作为组件键，切换账号时一并清理旧连接、订阅和未读数。 */
export function ChatProvider({ children }: { children: ReactNode }) {
  const { user, tokens, isLoading } = useAuth();
  return user && tokens && !isLoading
    ? <ActiveChatProvider key={String(user.id)} userId={String(user.id)} token={tokens.accessToken}>{children}</ActiveChatProvider>
    : <ChatContext.Provider value={{ unread: 0, connected: false, subscribe: () => () => undefined, invalidateUnread: () => undefined }}>{children}</ChatContext.Provider>;
}

/** 同一账号的各页面共享一个实时连接。令牌变化时重建连接，订阅者通过稳定的回调接收新事件。 */
function ActiveChatProvider({ userId, token, children }: { userId: string; token: string; children: ReactNode }) {
  const { refresh } = useAuth();
  const [unread, setUnread] = useState(0);
  const [connected, setConnected] = useState(false);
  const listeners = useRef(new Set<Listener>());
  const hasConnected = useRef(false);
  const requestUnread = useRef(() => {});
  /** 订阅函数返回注销回调，页面卸载或切换会话时应取消订阅。 */
  const subscribe = useCallback((listener: Listener) => {
    listeners.current.add(listener);
    return () => { listeners.current.delete(listener); };
  }, []);
  const invalidateUnread = useCallback(() => requestUnread.current(), []);

  useEffect(() => {
    const api = chatService(token);
    const abort = new AbortController();
    let socket: WebSocket | null = null;
    let heartbeat = 0;
    let retryTimer = 0;
    let unreadTimer = 0;
    let unreadVersion = 0;
    let retryMs = 1000;
    let forcedRefresh = false;
    const emit = (event: LiveEvent) => listeners.current.forEach(listener => listener(event));

    /** 短时间内的多次通知合并为一次查询。版本号用于丢弃较早请求迟到的响应，避免角标回退。 */
    const refreshUnread = () => {
      window.clearTimeout(unreadTimer);
      const version = ++unreadVersion;
      unreadTimer = window.setTimeout(() => {
        void api.unread(abort.signal).then(result => {
          if (!abort.signal.aborted && version === unreadVersion) setUnread(result.total);
        }).catch(() => {});
      }, 80);
    };
    requestUnread.current = refreshUnread;

    /** 断线后按指数退避重连，最多等待 30 秒。连接确认成功后重新从 1 秒开始。 */
    const schedule = () => {
      if (abort.signal.aborted) return;
      window.clearTimeout(retryTimer);
      retryTimer = window.setTimeout(() => { void connect(); }, retryMs);
      retryMs = Math.min(retryMs * 2, 30_000);
    };
    const connect = async () => {
      try {
        // 每次连接都重新领取一次性票据，避免将登录令牌写入 WebSocket 地址。
        const ticket = await api.ticket(abort.signal);
        if (abort.signal.aborted) return;
        const configuredOrigin = (import.meta.env.VITE_API_BASE_URL as string | undefined) || window.location.origin;
        const url = new URL(ticket.wsUrl, new URL(configuredOrigin, window.location.href));
        if (url.protocol === "http:") url.protocol = "ws:";
        if (url.protocol === "https:") url.protocol = "wss:";
        url.searchParams.set("ticket", ticket.ticket);
        const connection = new WebSocket(url);
        socket = connection;
        let lastPong = Date.now();
        let lastPing = 0;
        let clockOffset: number | undefined;
        let reconnected = hasConnected.current;
        // 接收时间随心跳成批上报，用于估算投递耗时。用户是否已读由会话页面单独上报。
        const observed: Array<{ id: string; receivedAt: number }> = [];
        const ping = () => {
          if (connection.readyState !== WebSocket.OPEN) return;
          lastPing = Date.now();
          connection.send(JSON.stringify({ type: "ping", data: { reconnected, observed: observed.splice(0, 10) } }));
          reconnected = false;
        };
        connection.onmessage = event => {
          if (abort.signal.aborted || socket !== connection) return;
          let frame: ChatFrame;
          try { frame = JSON.parse(event.data) as ChatFrame; } catch { return; }
          if (frame.type === "connected") {
            if (frame.data.userId !== userId) { connection.close(); return; }
            retryMs = 1000;
            lastPong = Date.now();
            clockOffset = Date.parse(frame.data.serverTime) - lastPong;
            hasConnected.current = true;
            setConnected(true);
            refreshUnread();
            ping();
            // 定时检查心跳间隔。长时间没有收到 pong 时关闭连接，由关闭回调统一安排重连。
            heartbeat = window.setInterval(() => {
              if (Date.now() - lastPong >= 60_000) connection.close();
              else if (Date.now() - lastPing >= 25_000) ping();
            }, 5000);
          } else if (frame.type === "pong") {
            lastPong = Date.now();
            // 以往返时间中点估算客户端与服务端的时钟偏差，减小本机时钟对投递统计的影响。
            clockOffset = Date.parse(frame.data.serverTime) - (lastPong + lastPing) / 2;
          } else if (frame.type === "msg.new" && frame.data.receiverId === userId && Number.isFinite(clockOffset)) {
            observed.push({ id: frame.data.id, receivedAt: Math.round(Date.now() + (clockOffset ?? 0)) });
            if (observed.length >= 10) ping();
          } else if (frame.type === "conversation.updated") {
            refreshUnread();
          }
          emit(frame);
        };
        connection.onerror = () => connection.close();
        connection.onclose = () => {
          if (abort.signal.aborted || socket !== connection) return;
          socket = null;
          window.clearInterval(heartbeat);
          setConnected(false);
          schedule();
        };
      } catch (error) {
        if (error instanceof ApiError && error.status === 401 && !forcedRefresh && !abort.signal.aborted) {
          forcedRefresh = true;
          void refresh(true);
        }
        schedule();
      }
    };
    /** 可见页面在恢复网络、切回前台或定时触发时重新查询，补齐断线期间可能遗漏的事件。 */
    const synchronize = () => {
      if (document.visibilityState !== "visible") return;
      refreshUnread();
      emit({ type: "sync" });
    };
    setConnected(false);
    refreshUnread();
    void connect();
    const timer = window.setInterval(synchronize, 60_000);
    document.addEventListener("visibilitychange", synchronize);
    window.addEventListener("online", synchronize);
    return () => {
      // 令牌或账号变化时取消旧请求，再释放套接字、计时器和页面监听器。
      abort.abort();
      socket?.close();
      window.clearInterval(timer);
      window.clearInterval(heartbeat);
      window.clearTimeout(retryTimer);
      window.clearTimeout(unreadTimer);
      document.removeEventListener("visibilitychange", synchronize);
      window.removeEventListener("online", synchronize);
      requestUnread.current = () => {};
    };
  }, [refresh, token, userId]);

  const value = useMemo(() => ({ unread, connected, subscribe, invalidateUnread }),
    [unread, connected, subscribe, invalidateUnread]);
  return <ChatContext.Provider value={value}>{children}</ChatContext.Provider>;
}

export const useChat = () => useContext(ChatContext);
