import type { ReactNode } from "react";
import styles from "./EmptyState.module.css";

type EmptyStateProps = {
  icon: ReactNode;
  title: string;
  description?: string;
  action?: ReactNode;
};

const EmptyState = ({ icon, title, description, action }: EmptyStateProps) => (
  <div className={styles.emptyCard}>
    <span className={styles.icon}>{icon}</span>
    <div className={styles.title}>{title}</div>
    {description ? <div className={styles.description}>{description}</div> : null}
    {action}
  </div>
);

export default EmptyState;
