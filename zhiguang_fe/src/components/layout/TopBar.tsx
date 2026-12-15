import { useEffect, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { useAuth } from "@/context/AuthContext";
import { searchService } from "@/services/searchService";
import { mockSuggest, USE_MOCK_DATA } from "@/mock/mockData";
import { CloseIcon, SearchIcon } from "@/components/icons/Icon";
import styles from "./TopBar.module.css";

const HOT_KEYWORDS = ["Spring 事务", "学习方法", "产品思维", "知识管理", "AI 大模型", "职场沟通"];

const TopBar = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const { user, isLoading } = useAuth();
  const [keyword, setKeyword] = useState("");
  const [focused, setFocused] = useState(false);
  const [suggestions, setSuggestions] = useState<string[]>([]);
  const [suggestLoading, setSuggestLoading] = useState(false);


  // 进入搜索页时，把地址栏关键词同步到搜索框
  useEffect(() => {
    if (location.pathname === "/search") {
      const current = new URLSearchParams(location.search).get("q") ?? "";
      setKeyword(current);
    }
  }, [location.pathname, location.search]);

  useEffect(() => {
    if (!focused) return;
    const text = keyword.trim();
    setSuggestLoading(false);
    setSuggestions(text ? [] : HOT_KEYWORDS);
    if (!text) return;

    // 每个输入版本独占一个信号。即使请求已经发出，失焦、清空或切词后也不能再写入。
    const request = new AbortController();
    const timer = window.setTimeout(async () => {
      setSuggestLoading(true);
      try {
        const resp = USE_MOCK_DATA
          ? mockSuggest(text)
          : await searchService.suggest(text, 8, request.signal);
        if (!request.signal.aborted) setSuggestions(resp.items ?? []);
      } catch {
        if (!request.signal.aborted) setSuggestions([]);
      } finally {
        if (!request.signal.aborted) setSuggestLoading(false);
      }
    }, 260);
    return () => {
      window.clearTimeout(timer);
      request.abort();
    };
  }, [keyword, focused]);

  const submitSearch = (value?: string) => {
    const text = (value ?? keyword).trim();
    if (!text) return;
    setKeyword(text);
    setFocused(false);
    navigate(`/search?q=${encodeURIComponent(text)}`);
  };

  const handleBlur = () => {
    setFocused(false);
  };

  return (
    <header className={styles.topbar}>
      <div className={styles.left}>
        <Link to="/" className={styles.brand} aria-label="见界首页">
          <img src="/logo-mark.png" alt="见界" className={styles.brandMark} />
          <span className={styles.brandWord}>见界</span>
        </Link>
      </div>

      <div className={styles.searchArea}>
        <div className={`${styles.searchBox} ${focused ? styles.searchBoxFocused : ""}`}>
          <input
            className={styles.searchInput}
            value={keyword}
            placeholder="搜索知文、话题或创作者"
            aria-label="搜索"
            onChange={(event) => setKeyword(event.target.value)}
            onFocus={() => setFocused(true)}
            onBlur={handleBlur}
            onKeyDown={(event) => {
              if (event.key === "Enter") submitSearch();
            }}
          />
          {keyword ? (
            <button
              type="button"
              className={styles.clearButton}
              aria-label="清空搜索"
              onMouseDown={(event) => event.preventDefault()}
              onClick={() => setKeyword("")}
            >
              <CloseIcon width={14} height={14} />
            </button>
          ) : null}
          <button
            type="button"
            className={styles.searchButton}
            aria-label="搜索"
            onMouseDown={(event) => event.preventDefault()}
            onClick={() => submitSearch()}
          >
            <SearchIcon width={17} height={17} strokeWidth={2} />
          </button>
        </div>

        {focused ? (
          <div className={styles.dropdown}>
            <div className={styles.dropdownTitle}>
              {keyword.trim() ? (suggestLoading ? "正在联想…" : "搜索联想") : "热门搜索"}
            </div>
            {keyword.trim() ? (
              suggestions.length ? (
                <div className={styles.suggestList}>
                  {suggestions.map((item) => (
                    <button
                      key={item}
                      type="button"
                      className={styles.suggestItem}
                      onMouseDown={() => submitSearch(item)}
                    >
                      <SearchIcon width={15} height={15} />
                      <span>{item}</span>
                    </button>
                  ))}
                </div>
              ) : (
                <div className={styles.dropdownEmpty}>
                  {suggestLoading ? "正在联想…" : "暂无联想结果，回车直接搜索"}
                </div>
              )
            ) : (
              <div className={styles.hotList}>
                {suggestions.map((item) => (
                  <button
                    key={item}
                    type="button"
                    className={styles.hotChip}
                    onMouseDown={() => submitSearch(item)}
                  >
                    {item}
                  </button>
                ))}
              </div>
            )}
          </div>
        ) : null}
      </div>

      <div className={styles.right}>
        <Link to="/create" className={styles.rightLink}>
          创作中心
        </Link>
        <Link to="/learn" className={styles.rightLink}>
          学习中心
        </Link>
        {user ? (
          <Link to="/profile" className={styles.avatarLink} aria-label="个人主页">
            {user.avatar ? (
              <img src={user.avatar} alt={user.nickname} className={styles.avatarImg} />
            ) : (
              <span className={styles.avatarFallback}>
                {(user.nickname || "知").trim().charAt(0)}
              </span>
            )}
          </Link>
        ) : !isLoading ? (
          <button
            type="button"
            className={styles.loginButton}
            onClick={() =>
              navigate("/login", {
                replace: false,
                state: { from: location.pathname + location.search + location.hash }
              })
            }
          >
            登录
          </button>
        ) : null}
      </div>
    </header>
  );
};

export default TopBar;
