export type ChatType = "text" | "image";

/** 会话对端的展示信息。请求使用用户 ID，公开账号 zgId 仅用于展示。 */
export type ChatPeer = {
  id: string;
  nickname: string;
  avatar: string | null;
  zgId: string | null;
};

/** 当前用户视角的会话摘要。双方各有独立的已读位置，新建且未发消息的会话没有最近消息。 */
export type ChatConversation = {
  id: string;
  peer: ChatPeer;
  unreadCount: number;
  lastReadMessageId: string | null;
  lastReadSequence: string | null;
  peerLastReadMessageId: string | null;
  peerLastReadSequence: string | null;
  lastMessage: {
    id: string;
    senderId: string;
    type: ChatType;
    preview: string;
    createdAt: string;
  } | null;
  lastMessageAt: string | null;
};

/** 长整型 ID 和序号使用字符串传输。ID 用于去重和分页定位，sequence 决定会话内顺序。 */
export type ChatMessage = {
  id: string;
  conversationId: string;
  sequence: string;
  senderId: string;
  receiverId: string;
  clientMsgId: string;
  type: ChatType;
  content: string | null;
  /** 图片消息的媒体元数据，图片本身通过鉴权接口获取。 */
  payload: { mediaId: string; contentType: string; sizeBytes: number; width: number; height: number } | null;
  status: "normal" | "withdrawn";
  createdAt: string;
};

/** 客户端处理的实时帧。通过 type 区分连接与心跳响应、新消息、会话更新及已读通知。 */
export type ChatFrame =
  | { type: "connected"; data: { userId: string; serverTime: string } }
  | { type: "pong"; data: { serverTime: string } }
  | { type: "msg.new"; data: ChatMessage; committedAt: string }
  | { type: "conversation.updated"; data: { conversationId: string } }
  | { type: "msg.read"; data: { conversationId: string; readerId: string; lastReadMessageId: string; lastReadSequence: string } };
