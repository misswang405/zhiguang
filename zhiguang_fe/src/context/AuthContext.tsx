import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState
} from "react";
import type { ReactNode } from "react";
import { authService } from "@/services/authService";
import type {
    AuthenticatedUser,
    LoginRequest,
    LoginResponse,
    RegisterRequest,
    TokenResponse
} from "@/types/auth";

type AuthTokens = {
  accessToken: string;
  refreshToken: string;
  expiresAt: number;
};

type AuthContextValue = {
  user: AuthenticatedUser | null;
  isLoading: boolean;
  tokens: AuthTokens | null;
  login: (payload: LoginRequest) => Promise<void>;
  register: (payload: RegisterRequest) => Promise<AuthenticatedUser>;
  logout: () => Promise<void>;
  refresh: (force?: boolean) => Promise<void>;
  reloadUser: () => Promise<void>;
};

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

const STORAGE_KEY = "zhiguang_auth_tokens";
const USER_STORAGE_KEY = "zhiguang_current_user";

const readStoredTokens = (): AuthTokens | null => {
  if (typeof window === "undefined") {
    return null;
  }
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as AuthTokens;
    if (!parsed.accessToken || !parsed.refreshToken || !parsed.expiresAt) return null;
    return parsed;
  } catch {
    return null;
  }
};

const persistTokens = (tokens: AuthTokens | null) => {
  if (typeof window === "undefined") {
    return;
  }
  if (!tokens) {
    localStorage.removeItem(STORAGE_KEY);
    return;
  }
  localStorage.setItem(STORAGE_KEY, JSON.stringify(tokens));
};

const readStoredUser = (): AuthenticatedUser | null => {
  if (typeof window === "undefined") return null;
  try {
    const raw = localStorage.getItem(USER_STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as AuthenticatedUser;
    if (!parsed || typeof parsed !== "object") return null;
    return parsed;
  } catch {
    return null;
  }
};

const persistUser = (user: AuthenticatedUser | null) => {
  if (typeof window === "undefined") return;
  if (!user) {
    localStorage.removeItem(USER_STORAGE_KEY);
    return;
  }
  try {
    localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(user));
  } catch {
    // ignore
  }
};

const parseInstantToMillis = (value: string): number => {
  const numeric = Number(value);
  if (!Number.isNaN(numeric)) {
    return numeric > 1e12 ? numeric : numeric * 1000;
  }
  const t = Date.parse(value);
  return Number.isNaN(t) ? Date.now() + 10 * 60 * 1000 : t;
};

const toTokens = (token: TokenResponse): AuthTokens => ({
  accessToken: token.accessToken,
  refreshToken: token.refreshToken,
  expiresAt: parseInstantToMillis(token.accessTokenExpiresAt)
});

type AuthProviderProps = {
  children: ReactNode;
};

export const AuthProvider = ({ children }: AuthProviderProps) => {
  const [tokens, setTokens] = useState<AuthTokens | null>(() => readStoredTokens());
  const [user, setUser] = useState<AuthenticatedUser | null>(() => readStoredUser());
  const [isLoading, setIsLoading] = useState<boolean>(!!tokens);
  const fetchingRef = useRef<Promise<void> | null>(null);
  const activeToken = useRef(tokens?.accessToken ?? null);

  const applyTokens = useCallback((next: AuthTokens | null) => {
    activeToken.current = next?.accessToken ?? null;
    setTokens(next);
    persistTokens(next);
  }, []);

  const fetchUser = useCallback(async (accessToken: string) => {
    try {
      const profile = await authService.fetchCurrentUser(accessToken);
      if (activeToken.current !== accessToken) return;
      setUser(profile);
      persistUser(profile);
    } catch (error) {
      if (activeToken.current !== accessToken) return;
      console.error("获取用户信息失败", error);
      setUser(null);
      applyTokens(null);
      persistUser(null);
    }
  }, [applyTokens]);

  useEffect(() => {
    if (!tokens) {
      setIsLoading(false);
      return;
    }

    if (!fetchingRef.current) {
      const task = fetchUser(tokens.accessToken).finally(() => {
        fetchingRef.current = null;
        setIsLoading(false);
      });
      fetchingRef.current = task;
    }
  }, [tokens, fetchUser]);

  

  const login = useCallback(
    async (payload: LoginRequest) => {
      const response = await authService.login(payload);
      const nextTokens = toTokens(response.token);
      applyTokens(nextTokens);
      setUser(response.user);
      persistUser(response.user);
      await fetchUser(nextTokens.accessToken);
    },
    [applyTokens, fetchUser]
  );

  const register = useCallback(async (payload: RegisterRequest) => {
    const result = await authService.register(payload);
    // 注册成功后直接登录：写入令牌与用户信息
    const nextTokens = toTokens(result.token);
    applyTokens(nextTokens);
    const userInfo = result.user as AuthenticatedUser;
    setUser(userInfo);
    persistUser(userInfo);
    // 为保证信息最新，拉取一次 /auth/me
    await fetchUser(nextTokens.accessToken);
    return userInfo;
  }, [applyTokens, fetchUser]);

  const logout = useCallback(async () => {
    applyTokens(null);
    setUser(null);
    persistUser(null);
    if (tokens) {
      try {
        await authService.logout({ refreshToken: tokens.refreshToken }, tokens.accessToken);
      } catch (error) {
        console.warn("注销请求失败，继续清除本地状态", error);
      }
    }
  }, [applyTokens, tokens]);

  const refresh = useCallback(async (force = false) => {
    if (!tokens) return;
    try {
      if (!force && Date.now() < tokens.expiresAt - 5_000) {
        return;
      }
      const result = await authService.refresh(tokens.refreshToken);
      if (activeToken.current !== tokens.accessToken) return;
      const nextTokens = toTokens(result);
      applyTokens(nextTokens);
      await fetchUser(nextTokens.accessToken);
    } catch (error) {
      if (activeToken.current !== tokens.accessToken) return;
      console.error("刷新登录状态失败", error);
      await logout();
    }
  }, [tokens, applyTokens, fetchUser, logout]);

  const reloadUser = useCallback(async () => {
    if (!tokens) return;
    await fetchUser(tokens.accessToken);
  }, [tokens, fetchUser]);

  useEffect(() => {
    if (!tokens) {
      return;
    }
    const timer = window.setInterval(() => {
      void refresh();
    }, 60_000);
    return () => window.clearInterval(timer);
  }, [tokens, refresh]);

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      tokens,
      isLoading,
      login,
      register,
      logout,
      refresh,
      reloadUser
    }),
    [user, tokens, isLoading, login, register, logout, refresh, reloadUser]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
};

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error("useAuth 必须在 AuthProvider 内部使用");
  }
  return context;
};
