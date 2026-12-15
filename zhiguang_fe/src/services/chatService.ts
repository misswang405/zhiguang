import { apiFetch, ApiError } from "./apiClient";
import type { ChatConversation, ChatMessage } from "@/types/chat";

const prefix = "/api/v1/chat";
const conversation = (id: string) => prefix + "/conversations/" + encodeURIComponent(id);

/** 创建使用当前访问令牌的私信接口集合。查询可由调用方取消，上传与发送分别设置超时。 */
export function chatService(accessToken: string) {
  const get = <T,>(url: string, signal?: AbortSignal) => apiFetch<T>(url, { accessToken, signal });
  const post = <T,>(url: string, body?: unknown, signal?: AbortSignal) =>
    apiFetch<T>(url, { method: "POST", body, accessToken, signal });

  return {
    /** 同一对用户复用已有会话，调用方按响应中的会话 ID 导航。 */
    create: (peerUserId: string, signal?: AbortSignal) =>
      post<{ conversation: ChatConversation; created: boolean }>(prefix + "/conversations", { peerUserId }, signal),
    /** 首页省略游标，后续直接传入服务端返回的 nextCursor。 */
    list: (cursor?: string, signal?: AbortSignal) =>
      get<{ items: ChatConversation[]; nextCursor: string | null }>(
        prefix + "/conversations" + (cursor ? "?cursor=" + encodeURIComponent(cursor) : ""), signal),
    detail: (id: string, signal?: AbortSignal, opened = false) =>
      get<ChatConversation>(conversation(id) + (opened ? "?opened=true" : ""), signal),
    /** beforeMessageId 向前翻历史，afterMessageId 向后补消息。两个游标不能同时传入。 */
    messages: (id: string, params: { beforeMessageId?: string; afterMessageId?: string; limit?: number } = {}, signal?: AbortSignal) => {
      const query = new URLSearchParams();
      // 最新页没有分页锚点，省略未提供的参数；增量起点 "0" 仍须传给服务端。
      Object.entries(params).forEach(([key, value]) => {
        if (value !== undefined) query.set(key, String(value));
      });
      return get<{ items: ChatMessage[]; hasMore: boolean; nextBeforeMessageId: string | null; nextAfterMessageId: string | null }>(
        conversation(id) + "/messages?" + query, signal);
    },
    /** 超时并不代表服务端未保存消息。重试须保留 clientMsgId 和原始内容。 */
    send: (body: { conversationId: string; clientMsgId: string; type: "text" | "image"; content?: string; mediaId?: string }) =>
      post<{ message: ChatMessage; duplicated: boolean }>(prefix + "/messages", body, AbortSignal.timeout(20_000)),
    /** 上报用户已看到的消息 ID，服务端按会话内序号判断是否需要推进。 */
    read: (id: string, lastReadMessageId: string, signal?: AbortSignal) =>
      post<{ lastReadSequence: string | null; unreadCount: number; totalUnread: number }>(
        conversation(id) + "/read", { lastReadMessageId }, signal),
    unread: (signal?: AbortSignal) => get<{ total: number; conversations: number }>(prefix + "/unread-summary", signal),
    /** 使用与后续图片消息一致的 clientMsgId 上传，取得绑定所需的 mediaId。 */
    upload: (id: string, clientMsgId: string, file: File) => {
      const form = new FormData();
      form.set("clientMsgId", clientMsgId);
      form.set("file", file);
      return post<{ mediaId: string }>(conversation(id) + "/images", form, AbortSignal.timeout(60_000));
    },
    /** 使用会话 ID 和消息 ID 获取授权图片，调用方负责释放 Blob 对象地址。 */
    image: (id: string, messageId: string, variant: "thumbnail" | "original", signal: AbortSignal) =>
      apiFetch<Blob>(conversation(id) + "/messages/" + encodeURIComponent(messageId) + "/image?variant=" + variant,
        { accessToken, signal, responseType: "blob" }),
    /** 每次 WebSocket 握手前获取新票据，失败重连时不可复用旧票据。 */
    ticket: (signal: AbortSignal) =>
      post<{ ticket: string; wsUrl: string }>(prefix + "/ws-ticket", undefined, signal)
  };
}

export type ChatService = ReturnType<typeof chatService>;

/** 将对端不可用和会话不可见转换为页面提示，无法识别的网络错误使用调用方提供的兜底文案。 */
export function chatError(error: unknown, fallback: string): string {
  if (error instanceof ApiError && typeof error.data === "object" && error.data !== null && "code" in error.data) {
    const code = error.data.code;
    if (code === "DM_PEER_NOT_FOUND" || code === "DM_PEER_UNAVAILABLE") {
      return "暂时无法向该用户发送私信";
    }
    if (code === "DM_CONVERSATION_NOT_FOUND") return "会话不可用";
    return error.message;
  }
  return fallback;
}
