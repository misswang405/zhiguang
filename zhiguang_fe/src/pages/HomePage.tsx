import { useEffect, useMemo, useState } from "react";
import AppLayout from "@/components/layout/AppLayout";
import CourseCard from "@/components/cards/CourseCard";
import LikeFavBar from "@/components/common/LikeFavBar";
import { knowpostService } from "@/services/knowpostService";
import { mockFeedResponse, USE_MOCK_DATA } from "@/mock/mockData";
import type { FeedItem } from "@/types/knowpost";
import styles from "./HomePage.module.css";

const CATEGORIES = [
  "推荐",
  "编程",
  "学习",
  "产品",
  "AI",
  "阅读",
  "写作",
  "职场",
  "校园",
  "效率",
  "创作",
  "知识管理",
  "生活"
];

const HomePage = () => {
  const [items, setItems] = useState<FeedItem[]>([]);
  const [activeCategory, setActiveCategory] = useState("推荐");
  const [loading, setLoading] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    const run = async () => {
      setLoading(true);
      setError(null);
      try {
        const resp = USE_MOCK_DATA ? mockFeedResponse() : await knowpostService.feed(1, 30);
        if (!cancelled) {
          setItems(resp.items ?? []);
        }
      } catch (err) {
        const msg = err instanceof Error ? err.message : "加载失败";
        if (!cancelled) setError(msg);
      } finally {
        if (!cancelled) setLoading(false);
      }
    };
    run();
    return () => {
      cancelled = true;
    };
  }, []);

  const filteredItems = useMemo(() => {
    if (activeCategory === "推荐") return items;
    return items.filter(item => {
      const tagHit = (item.tags ?? []).includes(activeCategory);
      const jsonHit = (item.tagJson ?? "").includes(activeCategory);
      return tagHit || jsonHit;
    });
  }, [items, activeCategory]);

  return (
    <AppLayout>
      <div className={styles.categoryBar}>
        <div className={styles.categoryList} role="tablist" aria-label="内容分类">
          {CATEGORIES.map(category => (
            <button
              key={category}
              type="button"
              role="tab"
              aria-selected={activeCategory === category}
              className={`${styles.category} ${activeCategory === category ? styles.categoryActive : ""}`}
              onClick={() => setActiveCategory(category)}
            >
              {category}
            </button>
          ))}
        </div>
      </div>

      {error ? <div className={styles.error}>{error}</div> : null}

      {loading ? (
        <div className={styles.masonry} aria-label="内容加载中">
          {Array.from({ length: 10 }).map((_, index) => (
            <div key={`skeleton-${index}`} className={styles.masonryItem}>
              <div className={`${styles.skeletonCover} ${styles[`skeletonRatio${index % 4}`]}`} />
              <div className={styles.skeletonLine} />
              <div className={styles.skeletonMeta}>
                <span className={styles.skeletonDot} />
                <span className={styles.skeletonName} />
              </div>
            </div>
          ))}
        </div>
      ) : (
        <>
          <div className={styles.masonry}>
            {filteredItems.map(item => (
              <div key={item.id} className={styles.masonryItem}>
                <CourseCard
                  id={item.id}
                  title={item.title}
                  summary={item.description ?? ""}
                  tags={item.tags ?? []}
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
                  isTop={item.isTop}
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

          {!filteredItems.length ? (
            <div className={styles.empty}>
              <div className={styles.emptyIcon}>✦</div>
              <p className={styles.emptyTitle}>这个分类还在等待第一篇知文</p>
              <p className={styles.emptyText}>换个分类看看，或者成为第一个分享的人。</p>
              <button
                type="button"
                className="primary-button"
                onClick={() => setActiveCategory("推荐")}
              >
                回到推荐
              </button>
            </div>
          ) : null}
        </>
      )}
    </AppLayout>
  );
};

export default HomePage;
