import { Link, Outlet, useLocation } from "react-router-dom";
import AppLayout from "@/components/layout/AppLayout";
import MainHeader from "@/components/layout/MainHeader";
import EmptyState from "@/components/common/EmptyState";
import { LockIcon } from "@/components/icons/Icon";
import { useAuth } from "@/context/AuthContext";
import styles from "./RequireAuth.module.css";

/**
 * 需要登录才能访问的路由守卫：未登录时在页面内展示「去登录」入口，登录成功后回到原地址。
 */
const RequireAuth = () => {
  const { user, isLoading } = useAuth();
  const location = useLocation();

  if (isLoading) {
    return <div className={styles.loading}>正在验证登录状态…</div>;
  }

  if (!user) {
    const from = `${location.pathname}${location.search}${location.hash}`;

    return (
      <AppLayout
        header={
          <MainHeader
            headline="需要登录"
            subtitle="该页面仅对已登录用户开放"
          />
        }
      >
        <EmptyState
          icon={<LockIcon width={34} height={34} />}
          title="登录后即可查看"
          description="登录见界，继续你的学习、创作与交流"
          action={
            <Link to="/login" replace state={{ from }} className="primary-button">
              去登录
            </Link>
          }
        />
      </AppLayout>
    );
  }

  return <Outlet />;
};

export default RequireAuth;
