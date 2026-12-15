/**
 * 内容社区风格的计数展示：10000 → 1万，12800 → 1.3万
 */
export const formatCount = (value: number): string => {
  if (!Number.isFinite(value) || value <= 0) return "0";
  if (value < 10000) return String(Math.round(value));
  const wan = value / 10000;
  const text = wan >= 10 ? String(Math.round(wan)) : wan.toFixed(1).replace(/\.0$/, "");
  return `${text}万`;
};
