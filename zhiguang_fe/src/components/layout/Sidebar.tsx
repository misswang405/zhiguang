import { useEffect, useRef, useState } from "react";
import { NavLink, useLocation, useNavigate } from "react-router-dom";
import AuthStatus from "@/features/auth/AuthStatus";
import { useAuth } from "@/context/AuthContext";
import { useChat } from "@/context/ChatContext";
import {
  BellIcon,
  CloseIcon,
  CreateIcon,
  HomeIcon,
  InfoIcon,
  LogoutIcon,
  MessageIcon,
  MoreIcon,
  ProfileIcon,
  SearchIcon,
  StudyIcon
} from "@/components/icons/Icon";
import styles from "./Sidebar.module.css";

const navItems = [
  { to: "/", label: "发现", Icon: HomeIcon },
  { to: "/search", label: "探索", Icon: SearchIcon },
  { to: "/learn", label: "学习", Icon: StudyIcon },
  { to: "/create", label: "创作", Icon: CreateIcon },
  { to: "/messages", label: "私信", Icon: MessageIcon },
  { to: "/notifications", label: "通知", Icon: BellIcon },
  { to: "/profile", label: "我的", Icon: ProfileIcon }
] as const;

// 移动端底部导航保持 5 项，避免小屏拥挤
const mobileNavItems = navItems.filter(
  ({ to }) => to !== "/messages" && to !== "/notifications"
);

const Sidebar = () => {
  const { user, logout } = useAuth();
  const { unread } = useChat();
  const navigate = useNavigate();
  const location = useLocation();
  const [moreOpen, setMoreOpen] = useState(false);
  const [aboutOpen, setAboutOpen] = useState(false);
  const moreWrapRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    setMoreOpen(false);
  }, [location.pathname]);

  useEffect(() => {
    if (!moreOpen) return;
    const onDocClick = (event: MouseEvent) => {
      if (!moreWrapRef.current?.contains(event.target as Node)) {
        setMoreOpen(false);
      }
    };
    document.addEventListener("mousedown", onDocClick);
    return () => document.removeEventListener("mousedown", onDocClick);
  }, [moreOpen]);

  useEffect(() => {
    if (!aboutOpen) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") setAboutOpen(false);
    };
    document.addEventListener("keydown", onKeyDown);
    return () => document.removeEventListener("keydown", onKeyDown);
  }, [aboutOpen]);

  const go = (path: string) => {
    setMoreOpen(false);
    navigate(path);
  };

  const handleLogout = async () => {
    setMoreOpen(false);
    try {
      await logout();
    } catch (error) {
      console.warn("退出登录失败", error);
    }
    navigate("/");
  };

  return (
    <>
      <aside className={styles.sidebar}>
        <nav className={styles.nav} aria-label="主导航">
          {navItems.map(({ to, label, Icon }) => (
            <NavLink
              key={to}
              to={to}
              end={to === "/"}
              className={({ isActive }) =>
                isActive ? `${styles.link} ${styles.linkActive}` : styles.link
              }
            >
              <Icon />
              <span className={styles.label}>{label}</span>
              {to === "/messages" && unread > 0 && <span className={styles.unreadDot} aria-label={unread + " 条未读私信"} />}
            </NavLink>
          ))}
        </nav>

        {user ? (
          <div className={styles.authBlock}>
            <AuthStatus />
          </div>
        ) : null}

        <div className={styles.spacer} />

        <div className={styles.bottomNav}>
          <div className={styles.moreWrap} ref={moreWrapRef}>
            <button
              type="button"
              className={styles.footerButton}
              aria-haspopup="menu"
              aria-expanded={moreOpen}
              onClick={() => setMoreOpen((open) => !open)}
            >
              <MoreIcon />
              <span className={styles.label}>更多</span>
            </button>
            {moreOpen ? (
              <div className={styles.moreMenu} role="menu">
                <button
                  type="button"
                  role="menuitem"
                  className={styles.moreItem}
                  onClick={() => go("/learn")}
                >
                  学习中心
                </button>
                <button
                  type="button"
                  role="menuitem"
                  className={styles.moreItem}
                  onClick={() => go("/create")}
                >
                  发布知文
                </button>
                <button
                  type="button"
                  role="menuitem"
                  className={styles.moreItem}
                  onClick={() => go("/profile")}
                >
                  我的主页
                </button>
                <button
                  type="button"
                  role="menuitem"
                  className={styles.moreItem}
                  onClick={() => go("/profile/edit")}
                >
                  编辑资料
                </button>
                {user ? (
                  <>
                    <span className={styles.menuDivider} role="separator" />
                    <button
                      type="button"
                      role="menuitem"
                      className={`${styles.moreItem} ${styles.moreDanger}`}
                      onClick={handleLogout}
                    >
                      <LogoutIcon width={16} height={16} />
                      退出登录
                    </button>
                  </>
                ) : null}
              </div>
            ) : null}
          </div>

          <button
            type="button"
            className={styles.footerButton}
            onClick={() => setAboutOpen(true)}
          >
            <InfoIcon />
            <span className={styles.label}>关于我们</span>
          </button>
        </div>
      </aside>

      <nav className={styles.mobileNav} aria-label="移动端导航">
        {mobileNavItems.map(({ to, label, Icon }) => (
          <NavLink
            key={to}
            to={to}
            end={to === "/"}
            className={({ isActive }) =>
              isActive ? `${styles.mobileLink} ${styles.mobileLinkActive}` : styles.mobileLink
            }
          >
            <Icon width={22} height={22} />
            <span>{label}</span>
          </NavLink>
        ))}
      </nav>

      {aboutOpen ? (
        <div
          className={styles.modalOverlay}
          role="presentation"
          onClick={() => setAboutOpen(false)}
        >
          <div
            className={styles.modal}
            role="dialog"
            aria-modal="true"
            aria-label="关于见界"
            onClick={(event) => event.stopPropagation()}
          >
            <button
              type="button"
              className={styles.modalClose}
              aria-label="关闭"
              onClick={() => setAboutOpen(false)}
            >
              <CloseIcon width={18} height={18} />
            </button>
            <img src="/logo-mark.png" alt="见界" className={styles.modalLogo} />
            <h2 className={styles.modalTitle}>见界 · JIANJIE</h2>
            <p className={styles.modalSlogan}>让知识被看见，让思想发光。</p>
            <p className={styles.modalText}>
              见界是一个面向校园与职场的知识分享社区。在这里，你可以记录真实经验、整理学习路径、
              和同路人交流想法，把零散的灵感沉淀成自己的知识资产。
            </p>
            <div className={styles.modalMeta}>© 2026 见界 · 内容由社区创作者共同贡献</div>
          </div>
        </div>
      ) : null}
    </>
  );
};

export default Sidebar;
