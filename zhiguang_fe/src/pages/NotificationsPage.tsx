import { Link } from "react-router-dom";
import AppLayout from "@/components/layout/AppLayout";
import MainHeader from "@/components/layout/MainHeader";
import EmptyState from "@/components/common/EmptyState";
import { BellIcon } from "@/components/icons/Icon";

const NotificationsPage = () => {
  return (
    <AppLayout
      header={<MainHeader headline="通知" subtitle="互动、关注与系统消息都在这里" />}
    >
      <EmptyState
        icon={<BellIcon width={34} height={34} />}
        title="暂无通知"
        description="还没有新的通知，发布知文或关注创作者后会有提醒"
        action={
          <Link to="/" className="ghost-button">
            前往首页
          </Link>
        }
      />
    </AppLayout>
  );
};

export default NotificationsPage;
