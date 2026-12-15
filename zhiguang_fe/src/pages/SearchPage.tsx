import { useEffect, useState } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import AppLayout from "@/components/layout/AppLayout";
import CourseCard from "@/components/cards/CourseCard";
import LikeFavBar from "@/components/common/LikeFavBar";
import { useAuth } from "@/context/AuthContext";
import { searchService } from "@/services/searchService";
import { mockSearch, USE_MOCK_DATA } from "@/mock/mockData";
import type { FeedItem } from "@/types/knowpost";
import styles from "./SearchPage.module.css";
import feedStyles from "./HomePage.module.css";

const HOT_TOPICS = [
  "Spring 事务",
  "学习方法",
  "产品思维",
  "知识管理",
  "AI 大模型",
  "职场沟通",
  "阅读系统",
  "写作方法"
];

const SearchPage = () => {
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const { user } = useAuth();
  const q = (searchParams.get("q") ?? "").trim();

  const [items, setItems] = useState<FeedItem[]>([]);
  const [after, setAfter] = useState<string | null>(null);
  const [hasMore, setHasMore] = useState<boolean>(false);
  const [loading, setLoading] = useState(false);
  const [loadMoreLoading, setLoadMoreLoading] = useState(false);

  useEffect(() => {
    let cancelled = false;
    if (!q) {
      setItems([]);
      setAfter(null);
      setHasMore(false);
      setLoading(false);
      return;
    }

    setLoading(true);
    const task = USE_MOCK_DATA
      ? Promise.resolve(mockSearch(q))
      : searchService.query({ q, size: 20 });

    task
      .then(resp => {
        if (cancelled) return;
        setItems(resp.items ?? []);
        setAfter(resp.nextAfter ?? null);
        setHasMore(!!resp.hasMore);
      })
      .catch(() => {
        if (cancelled) return;
        setItems([]);
        setAfter(null);
        setHasMore(false);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, [q]);

  const loadMore = async () => {
    if (!q || !after || loadMoreLoading) return;
    setLoadMoreLoading(true);
    try {
      const resp = USE_MOCK_DATA
        ? mockSearch(q)
        : await searchService.query({ q, size: 20, after });
      setItems(prev => [...prev, ...(resp.items ?? [])]);
      setAfter(resp.nextAfter ?? null);
      setHasMore(!!resp.hasMore);
    } catch {
      // 保持已有数据
    } finally {
      setLoadMoreLoading(false);
    }
  };

  const goSearch = (keyword: string) => {
    navigate(`/search?q=${encodeURIComponent(keyword)}`);
  };

  if (!q) {
    return (
      <AppLayout>
        <div className={styles.discover}>
          <div className={styles.discoverIcon}>⌕</div>
          <h1 className={styles.discoverTitle}>搜索你想了解的世界</h1>
          <p className={styles.discoverText}>
            在顶部搜索框输入主题、技能或创作者，看看大家正在分享什么。
          </p>
          <div className={styles.hotBlock}>
            <span className={styles.hotTitle}>大家都在搜</span>
            <div className={styles.hotList}>
              {HOT_TOPICS.map(topic => (
                <button
                  key={topic}
                  type="button"
                  className={styles.hotChip}
                  onClick={() => goSearch(topic)}
                >
                  {topic}
                </button>
              ))}
            </div>
          </div>
        </div>
      </AppLayout>
    );
  }

  return (
    <AppLayout>
      <div className={styles.resultHeader}>
        <div className={styles.resultTitleWrap}>
          <span className={styles.resultKicker}>SEARCH</span>
          <h1 className={styles.resultTitle}>“{q}” 的搜索结果</h1>
        </div>
        <span className={styles.resultMeta}>
          {loading ? "搜索中…" : `共 ${items.length} 篇知文`}
        </span>
      </div>

      {!user ? (
        <div className={styles.loginHint}>
          当前为未登录状态，登录后可获得更完整的推荐与学习记录。
        </div>
      ) : null}

      {loading ? (
        <div className={feedStyles.masonry} aria-label="搜索结果加载中">
          {Array.from({ length: 8 }).map((_, index) => (
            <div key={`search-skeleton-${index}`} className={feedStyles.masonryItem}>
              <div className={`${feedStyles.skeletonCover} ${feedStyles[`skeletonRatio${index % 4}`]}`} />
              <div className={feedStyles.skeletonLine} />
              <div className={feedStyles.skeletonMeta}>
                <span className={feedStyles.skeletonDot} />
                <span className={feedStyles.skeletonName} />
              </div>
            </div>
          ))}
        </div>
      ) : items.length ? (
        <>
          <div className={feedStyles.masonry}>
            {items.map(item => (
              <div key={item.id} className={feedStyles.masonryItem}>
                <CourseCard
                  id={item.id}
                  title={item.title}
                  summary={item.description ?? ""}
                  tags={item.tags ?? []}
                  isTop={item.isTop}
                  authorTags={(() => {
                    try {
                      return item.tagJson
                        ? ((JSON.parse(item.tagJson) as unknown[]).filter(
                            (tag): tag is string => typeof tag === "string"
                          ) as string[])
                        : [];
                    } catch {
                      return [];
                    }
                  })()}
                  teacher={{
                    name: item.authorNickname,
                    avatarUrl: item.authorAvatar ?? item.authorAvator
                  }}
                  coverImage={item.coverImage}
                  to={`/post/${item.id}`}
                  footerExtra={
                    <LikeFavBar
                      entityId={item.id}
                      compact
                      initialCounts={{
                        like: item.likeCount ?? 0,
                        fav: item.favoriteCount ?? 0
                      }}
                      initialState={{ liked: item.liked, faved: item.faved }}
                    />
                  }
                />
              </div>
            ))}
          </div>

          {hasMore ? (
            <button
              className={styles.loadMoreBtn}
              type="button"
              onClick={loadMore}
              disabled={loadMoreLoading}
            >
              {loadMoreLoading ? "加载中…" : "加载更多"}
            </button>
          ) : null}
        </>
      ) : (
        <div className={styles.empty}>
          <div className={styles.emptyIcon}>⌕</div>
          <p className={styles.emptyTitle}>没有找到与“{q}”相关的内容</p>
          <p className={styles.emptyText}>试试更短的关键词，或者看看这些热门话题。</p>
          <div className={styles.hotList}>
            {HOT_TOPICS.slice(0, 5).map(topic => (
              <button
                key={topic}
                type="button"
                className={styles.hotChip}
                onClick={() => goSearch(topic)}
              >
                {topic}
              </button>
            ))}
          </div>
        </div>
      )}
    </AppLayout>
  );
};

export default SearchPage;
