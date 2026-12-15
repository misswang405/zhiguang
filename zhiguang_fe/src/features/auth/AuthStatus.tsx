import { Link } from "react-router-dom";
import { useAuth } from "@/context/AuthContext";
import styles from "./AuthStatus.module.css";

const AuthStatus = () => {
  const { user, isLoading } = useAuth();

  if (isLoading) {
    return <div className={styles.loading}>加载中…</div>;
  }

  if (!user) {
    return null;
  }

  const displayName = user.nickname || "用户";
  const initial = displayName.trim().charAt(0) || "知";

  return (
    <Link to="/profile" className={styles.userCard} title="进入我的主页">
      <span className={styles.avatar}>
        {user.avatar ? (
          <img src={user.avatar} alt={displayName} className={styles.avatarImg} />
        ) : (
          initial
        )}
      </span>
      <span className={styles.userMeta}>
        <span className={styles.userName}>{displayName}</span>
        <span className={styles.userAlias}>{user.zhId ? `@${user.zhId}` : "见界创作者"}</span>
      </span>
    </Link>
  );
};

export default AuthStatus;
