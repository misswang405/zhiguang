import { useEffect, useRef, useState } from "react";
import type { ReactNode } from "react";
import clsx from "clsx";
import { Link } from "react-router-dom";
import { HeartIcon } from "@/components/icons/Icon";
import { useAuth } from "@/context/AuthContext";
import { knowpostService } from "@/services/knowpostService";
import { formatCount } from "@/utils/format";
import type { KnowpostDetailResponse, VisibleScope } from "@/types/knowpost";
import styles from "./CourseCard.module.css";

const COVER_RATIOS = ["3 / 4", "1 / 1", "4 / 5", "3 / 2"];

const TEXT_COVERS = [
  { background: "linear-gradient(158deg, #ffdce8 0%, #ffc6d8 100%)", color: "#3b2230" },
  { background: "linear-gradient(158deg, #f4ecd5 0%, #e9ddbe 100%)", color: "#3a3323" },
  { background: "linear-gradient(158deg, #e2ecda 0%, #cdddc0 100%)", color: "#26301f" },
  { background: "linear-gradient(158deg, #eae3f6 0%, #d8cdec 100%)", color: "#2d253c" },
  { background: "linear-gradient(158deg, #e1eff5 0%, #cbe3ee 100%)", color: "#22313a" },
  { background: "linear-gradient(158deg, #ffe7d4 0%, #ffd4b2 100%)", color: "#3b2a1d" }
];

const hashString = (value: string): number => {
  let hash = 0;
  for (let i = 0; i < value.length; i += 1) {
    hash = (hash * 31 + value.charCodeAt(i)) >>> 0;
  }
  return hash;
};

export type CourseCardProps = {
  id: string;
  title: string;
  summary: string;
  tags: string[];
  authorTags?: string[];
  isFree?: boolean;
  isTop?: boolean;
  teacher: {
    name: string;
    avatarText?: string;
    avatarUrl?: string;
  };
  stats?: {
    likes: number;
    views: number;
  };
  coverImage?: string;
  layout?: "vertical" | "horizontal";
  showPlayBadge?: boolean;
  footerExtra?: ReactNode;
  to?: string;
  className?: string;
  editable?: boolean;
  onChanged?: (action: "top" | "visibility" | "delete", payload?: unknown) => void;
};

const CourseCard = ({
  id,
  title,
  teacher,
  stats,
  coverImage,
  showPlayBadge,
  footerExtra,
  to,
  className,
  isTop,
  editable = false,
  onChanged
}: CourseCardProps) => {
  const { tokens } = useAuth();
  const [menuOpen, setMenuOpen] = useState(false);
  const [detail, setDetail] = useState<KnowpostDetailResponse | null>(null);
  const [menuLoading, setMenuLoading] = useState(false);
  const [menuError, setMenuError] = useState<string | null>(null);
  const buttonRef = useRef<HTMLButtonElement | null>(null);
  const menuRef = useRef<HTMLDivElement | null>(null);

  const seed = hashString(id || title);
  const coverRatio = COVER_RATIOS[seed % COVER_RATIOS.length];
  const textCover = TEXT_COVERS[seed % TEXT_COVERS.length];

  const loadDetailIfNeeded = async (postId: string) => {
    if (detail || menuLoading) return;
    try {
      setMenuLoading(true);
      const d = await knowpostService.detail(postId, tokens?.accessToken ?? undefined);
      setDetail(d);
    } catch (e) {
      const msg = e instanceof Error ? e.message : "加载详情失败";
      setMenuError(msg);
    } finally {
      setMenuLoading(false);
    }
  };

  const toggleMenu = async (postId: string) => {
    const next = !menuOpen;
    setMenuOpen(next);
    if (next) {
      await loadDetailIfNeeded(postId);
    }
  };

  // 点击卡片其他区域收起菜单
  useEffect(() => {
    if (!menuOpen) return;
    const onDocClick = (e: MouseEvent) => {
      const target = e.target as Node;
      const btn = buttonRef.current;
      const menu = menuRef.current;
      if (menu && menu.contains(target)) return;
      if (btn && btn.contains(target)) return;
      setMenuOpen(false);
    };
    document.addEventListener("mousedown", onDocClick, true);
    return () => document.removeEventListener("mousedown", onDocClick, true);
  }, [menuOpen]);

  const handleSetTop = async (postId: string, nextTop: boolean) => {
    try {
      if (!tokens?.accessToken) {
        setMenuError("请先登录");
        return;
      }
      setMenuLoading(true);
      await knowpostService.setTop(postId, nextTop, tokens.accessToken);
      setDetail(prev => (prev ? { ...prev, isTop: nextTop } : prev));
      setMenuOpen(false);
      onChanged?.("top", { isTop: nextTop });
    } catch (e) {
      const msg = e instanceof Error ? e.message : "设置置顶失败";
      setMenuError(msg);
    } finally {
      setMenuLoading(false);
    }
  };

  const handleSetVisibility = async (postId: string, visible: VisibleScope) => {
    try {
      if (!tokens?.accessToken) {
        setMenuError("请先登录");
        return;
      }
      setMenuLoading(true);
      await knowpostService.setVisibility(postId, visible, tokens.accessToken);
      setDetail(prev => (prev ? { ...prev, visible } : prev));
      setMenuOpen(false);
      onChanged?.("visibility", { visible });
    } catch (e) {
      const msg = e instanceof Error ? e.message : "设置可见性失败";
      setMenuError(msg);
    } finally {
      setMenuLoading(false);
    }
  };

  const handleDelete = async (postId: string) => {
    try {
      if (!tokens?.accessToken) {
        setMenuError("请先登录");
        return;
      }
      if (!window.confirm("确认删除这篇知文吗？删除后不可恢复")) return;
      setMenuLoading(true);
      await knowpostService.remove(postId, tokens.accessToken);
      setMenuOpen(false);
      onChanged?.("delete");
    } catch (e) {
      const msg = e instanceof Error ? e.message : "删除失败";
      setMenuError(msg);
    } finally {
      setMenuLoading(false);
    }
  };

  const pinned = detail?.isTop ?? isTop;

  const content = (
    <>
      <div className={styles.coverWrap} style={{ aspectRatio: coverRatio }}>
        {coverImage ? (
          <img className={styles.cover} src={coverImage} alt={title} loading="lazy" />
        ) : (
          <div
            className={styles.textCover}
            style={{ background: textCover.background, color: textCover.color }}
          >
            <span className={styles.quoteMark} aria-hidden="true">
              “
            </span>
            <span className={styles.coverTitle}>{title}</span>
            <span className={styles.coverBrand}>见界 · 知文</span>
          </div>
        )}

        {showPlayBadge ? (
          <span className={styles.playBadge} aria-label="视频">
            <svg width="18" height="18" viewBox="0 0 16 16" fill="none" aria-hidden="true">
              <polygon points="6,4 12,8 6,12" fill="currentColor" />
            </svg>
          </span>
        ) : null}

        {pinned ? <span className={styles.topBadge}>置顶</span> : null}
      </div>

      <h3 className={styles.title}>{title}</h3>

      <div className={styles.meta}>
        <div className={styles.author}>
          {teacher.avatarUrl ? (
            <img className={styles.avatarImg} src={teacher.avatarUrl} alt={teacher.name} loading="lazy" />
          ) : (
            <span className={styles.avatarFallback}>
              {teacher.avatarText ?? (teacher.name?.charAt(0) || "?")}
            </span>
          )}
          <span className={styles.authorName}>{teacher.name}</span>
        </div>

        <div className={styles.metaRight}>
          {footerExtra ?? (stats ? (
            <span className={styles.likeStat}>
              <HeartIcon width={15} height={15} strokeWidth={1.8} />
              {formatCount(stats.likes)}
            </span>
          ) : null)}
        </div>
      </div>
    </>
  );

  return (
    <article className={clsx(styles.card, className)}>
      {to ? (
        <Link to={to} className={styles.link}>
          {content}
        </Link>
      ) : (
        <div className={styles.link}>{content}</div>
      )}

      {editable ? (
        <>
          <button
            ref={buttonRef}
            type="button"
            className={styles.menuButton}
            onClick={() => toggleMenu(id)}
            aria-haspopup="true"
            aria-expanded={menuOpen}
            title="编辑"
          >
            ⋯
          </button>
          {menuOpen ? (
            <div ref={menuRef} className={styles.menuList} role="menu">
              {menuError ? <div className={styles.menuError}>{menuError}</div> : null}
              <button
                type="button"
                className={styles.menuItem}
                onClick={() => handleSetTop(id, !detail?.isTop)}
                disabled={menuLoading}
              >
                {detail?.isTop ? "取消置顶" : "置顶"}
              </button>
              <button
                type="button"
                className={styles.menuItem}
                onClick={() => handleSetVisibility(id, "public")}
                disabled={menuLoading}
              >
                设为公开
              </button>
              <button
                type="button"
                className={styles.menuItem}
                onClick={() => handleSetVisibility(id, "private")}
                disabled={menuLoading}
              >
                设为私密
              </button>
              <button
                type="button"
                className={clsx(styles.menuItem, styles.menuDanger)}
                onClick={() => handleDelete(id)}
                disabled={menuLoading}
              >
                删除
              </button>
            </div>
          ) : null}
        </>
      ) : null}
    </article>
  );
};

export default CourseCard;
