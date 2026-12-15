import type { FeedItem, FeedResponse, KnowpostDetailResponse } from "@/types/knowpost";
import type { SearchResponse, SuggestResponse } from "@/types/search";

export const USE_MOCK_DATA = import.meta.env.DEV && import.meta.env.VITE_USE_MOCK_DATA === "true";

const cover = (photoId: string) =>
  `https://images.unsplash.com/${photoId}?auto=format&fit=crop&w=900&q=80`;

const avatar = (photoId: string) =>
  `https://images.unsplash.com/${photoId}?auto=format&fit=crop&w=120&q=80`;

const mockItems: FeedItem[] = [
  {
    id: "mock-01",
    title: "Spring 事务传播行为，一张图讲清楚",
    description: "REQUIRED、REQUIRES_NEW、NESTED 到底怎么选？从一次真实的订单扣减问题出发，把事务边界画成图。",
    tags: ["编程", "Spring"],
    tagJson: JSON.stringify(["后端", "Java"]),
    authorNickname: "江屿",
    authorAvatar: avatar("photo-1500648767791-00dcc994a43e"),
    likeCount: 12800,
    favoriteCount: 6400,
    coverImage: cover("photo-1515879218367-8466d910aaa4"),
    visible: "public"
  },
  {
    id: "mock-02",
    title: "我的一周阅读系统：让读过的书真正留下来",
    description: "不追求读完更多，而是让每一次阅读都留下可以复用的线索。这里是我目前在用的轻量流程。",
    tags: ["阅读", "效率"],
    tagJson: JSON.stringify(["阅读", "效率"]),
    authorNickname: "周予安",
    authorAvatar: avatar("photo-1494790108377-be9c29b29330"),
    likeCount: 8600,
    favoriteCount: 4200,
    coverImage: cover("photo-1495446815901-a7297e633e8d"),
    visible: "public"
  },
  {
    id: "mock-03",
    title: "从用户反馈里找到真正的问题",
    description: "反馈不是需求清单。把原话还原到使用场景中，才能看见用户真正想完成的事情。",
    tags: ["产品", "用户研究"],
    tagJson: JSON.stringify(["产品", "用户研究"]),
    authorNickname: "顾言",
    authorAvatar: avatar("photo-1534528741775-53994a69daeb"),
    likeCount: 2140,
    favoriteCount: 1030,
    visible: "public"
  },
  {
    id: "mock-04",
    title: "给创作者的灵感采集卡片",
    description: "把一闪而过的念头留下来，等它们在合适的时间重新组合。",
    tags: ["创作", "灵感"],
    tagJson: JSON.stringify(["创作", "灵感"]),
    authorNickname: "夏野",
    authorAvatar: avatar("photo-1544005313-94ddf0286df2"),
    likeCount: 590,
    favoriteCount: 310,
    visible: "public"
  },
  {
    id: "mock-05",
    title: "如何建立自己的知识地图",
    description: "知识地图不是分类目录，它应该帮助你发现关联，也帮助你知道下一步该去哪里。",
    tags: ["知识管理", "学习"],
    tagJson: JSON.stringify(["学习", "知识管理"]),
    authorNickname: "程一",
    authorAvatar: avatar("photo-1507003211169-0a1dd7228f2d"),
    likeCount: 17600,
    favoriteCount: 9100,
    coverImage: cover("photo-1517842645767-c639042777db"),
    visible: "public"
  },
  {
    id: "mock-06",
    title: "大模型应用开发：RAG 到底解决了什么问题",
    description: "从知识时效、幻觉控制到检索评估，一篇写给产品与工程的 RAG 入门笔记。",
    tags: ["AI", "大模型"],
    tagJson: JSON.stringify(["AI", "工程"]),
    authorNickname: "陆拾",
    authorAvatar: avatar("photo-1472099645785-5658abf4ff4e"),
    likeCount: 32000,
    favoriteCount: 15800,
    coverImage: cover("photo-1519389950473-47ba0277781c"),
    visible: "public"
  },
  {
    id: "mock-07",
    title: "写给第一次实习的你：职场沟通的 5 个细节",
    description: "把「我不会」换成「我查过了这几种方案」，沟通成本会低很多。",
    tags: ["职场", "沟通"],
    tagJson: JSON.stringify(["职场", "成长"]),
    authorNickname: "沈青",
    authorAvatar: avatar("photo-1517841905240-472988babdf9"),
    likeCount: 4300,
    favoriteCount: 2100,
    coverImage: cover("photo-1556761175-b413da4baf72"),
    visible: "public"
  },
  {
    id: "mock-08",
    title: "宿舍里的高效学习法：我用三年验证的清单",
    description: "环境、节奏、复盘三件事做好，在宿舍也能进入深度学习状态。",
    tags: ["校园", "学习"],
    tagJson: JSON.stringify(["校园", "学习方法"]),
    authorNickname: "阿澈",
    authorAvatar: avatar("photo-1523240795612-9a054b0db644"),
    likeCount: 9800,
    favoriteCount: 5200,
    coverImage: cover("photo-1522202176988-66273c2fd55f"),
    visible: "public"
  },
  {
    id: "mock-09",
    title: "把复杂问题讲清楚的三个方法",
    description: "面对复杂主题时，先建立共同语境，再拆分关键变量，最后用一个可验证的例子收束观点。",
    tags: ["写作", "表达"],
    tagJson: JSON.stringify(["表达", "思考方法"]),
    authorNickname: "林默",
    authorAvatar: avatar("photo-1438761681033-6461ffad8d80"),
    likeCount: 12000,
    favoriteCount: 6800,
    coverImage: cover("photo-1455390582262-044cdead277a"),
    isTop: true,
    visible: "public"
  },
  {
    id: "mock-10",
    title: "Notion 之外的轻量笔记流",
    description: "工具越轻，记录越容易发生。分享我现在用的三件套。",
    tags: ["效率", "工具"],
    tagJson: JSON.stringify(["效率", "工具"]),
    authorNickname: "苏禾",
    authorAvatar: avatar("photo-1531123897727-8f129e1688ce"),
    likeCount: 760,
    favoriteCount: 400,
    visible: "public"
  },
  {
    id: "mock-11",
    title: "一次产品改版复盘：数据之外的判断",
    description: "改版上线两周，留存没涨，但客服工单降了一半。怎么判断这次改版到底成不成功？",
    tags: ["产品", "复盘"],
    tagJson: JSON.stringify(["产品", "复盘"]),
    authorNickname: "顾言",
    authorAvatar: avatar("photo-1534528741775-53994a69daeb"),
    likeCount: 2300,
    favoriteCount: 1100,
    coverImage: cover("photo-1454165804606-c3d57bc86b40"),
    visible: "public"
  },
  {
    id: "mock-12",
    title: "Java 并发面试，别只背八股",
    description: "从 AQS 到线程池参数，用一张调用链把并发知识串起来。",
    tags: ["编程", "Java"],
    tagJson: JSON.stringify(["后端", "Java"]),
    authorNickname: "江屿",
    authorAvatar: avatar("photo-1500648767791-00dcc994a43e"),
    likeCount: 15400,
    favoriteCount: 7900,
    coverImage: cover("photo-1498050108023-c5249f4df085"),
    visible: "public"
  },
  {
    id: "mock-13",
    title: "周末去了一趟旧书店",
    description: "在城南的旧书店待了一下午，找到一本 1998 年版的随笔集。",
    tags: ["生活", "记录"],
    tagJson: JSON.stringify(["生活", "阅读"]),
    authorNickname: "夏野",
    authorAvatar: avatar("photo-1544005313-94ddf0286df2"),
    likeCount: 320,
    favoriteCount: 160,
    coverImage: cover("photo-1507842217343-583bb7270b66"),
    visible: "public"
  },
  {
    id: "mock-14",
    title: "写作卡壳时，我会做的三件小事",
    description: "先写最丑的第一版，再把它讲给一个具体的人听，最后只改一个问题。",
    tags: ["写作", "创作"],
    tagJson: JSON.stringify(["写作", "创作"]),
    authorNickname: "林默",
    authorAvatar: avatar("photo-1438761681033-6461ffad8d80"),
    likeCount: 1800,
    favoriteCount: 900,
    visible: "public"
  },
  {
    id: "mock-15",
    title: "从 0 到 1 搭建个人知识库",
    description: "不折腾插件、不追求完美分类，先让信息能被找回来。",
    tags: ["知识管理", "效率"],
    tagJson: JSON.stringify(["知识管理", "效率"]),
    authorNickname: "程一",
    authorAvatar: avatar("photo-1507003211169-0a1dd7228f2d"),
    likeCount: 5600,
    favoriteCount: 3200,
    coverImage: cover("photo-1516321318423-f06f85e504b3"),
    visible: "public"
  },
  {
    id: "mock-16",
    title: "AI 时代，产品经理要补的三门课",
    description: "提示词只是表层，真正拉开差距的是问题定义、数据理解与评估能力。",
    tags: ["AI", "职场"],
    tagJson: JSON.stringify(["AI", "产品"]),
    authorNickname: "沈青",
    authorAvatar: avatar("photo-1517841905240-472988babdf9"),
    likeCount: 21000,
    favoriteCount: 10400,
    coverImage: cover("photo-1531482615713-2afd69097998"),
    visible: "public"
  }
];

export const mockFeedResponse = (items = mockItems): FeedResponse => ({
  items,
  page: 1,
  size: items.length,
  hasMore: false
});

export const mockMineResponse = () => mockFeedResponse(mockItems.slice(0, 2));

export const mockDetail = (id: string): KnowpostDetailResponse | null => {
  const item = mockItems.find(entry => entry.id === id);
  if (!item) return null;
  const markdown = [
    item.description,
    "",
    "## 先从一个真实场景说起",
    "",
    "这是用于页面展示的示例知文正文。真正的价值往往藏在具体情境里：你遇到了什么问题，当时做了哪些判断，后来又怎样修正。把这些过程写下来，比给出一个漂亮结论更有帮助。",
    "",
    "## 可以带走的三点",
    "",
    "1. 先把问题描述清楚，再寻找方法；",
    "2. 记录判断依据，而不只是结果；",
    "3. 定期回看，把旧笔记重新组织成自己的知识。",
    "",
    "> 见界 · 让知识被看见，让思想发光。"
  ].join("\n");
  return {
    id: item.id,
    title: item.title,
    description: item.description,
    contentUrl: `data:text/markdown;charset=utf-8,${encodeURIComponent(markdown)}`,
    images: item.coverImage ? [item.coverImage] : [],
    tags: item.tags,
    authorAvatar: item.authorAvatar,
    authorNickname: item.authorNickname,
    likeCount: item.likeCount ?? 0,
    favoriteCount: item.favoriteCount ?? 0,
    liked: false,
    faved: false,
    isTop: !!item.isTop,
    visible: "public",
    type: "image_text",
    publishTime: "2026-11-26T09:00:00Z"
  };
};

export const mockSearch = (q: string): SearchResponse => {
  const keyword = q.trim().toLowerCase();
  if (!keyword) return { items: [], nextAfter: null, hasMore: false };
  const items = mockItems.filter(item =>
    [item.title, item.description, ...item.tags, item.authorNickname]
      .join(" ")
      .toLowerCase()
      .includes(keyword)
  );
  return { items, nextAfter: null, hasMore: false };
};

export const mockSuggest = (prefix: string): SuggestResponse => {
  const values = [
    "Spring 事务",
    "学习方法",
    "产品思维",
    "知识管理",
    "AI 大模型",
    "职场沟通",
    "阅读系统",
    "写作方法"
  ];
  const key = prefix.trim();
  return { items: values.filter(value => value.includes(key)).slice(0, 6) };
};
