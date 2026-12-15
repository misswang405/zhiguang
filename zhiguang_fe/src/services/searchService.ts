import { apiFetch } from "./apiClient";
import type { SearchResponse, SuggestResponse } from "@/types/search";

const SEARCH_PREFIX = "/api/v1/search";

export const searchService = {
  query: (params: { q: string; size?: number; tags?: string; after?: string | null }, signal?: AbortSignal) => {
    const { q, size = 20, tags, after } = params;
    const usp = new URLSearchParams();
    usp.set("q", q);
    if (size) usp.set("size", String(size));
    if (tags) usp.set("tags", tags);
    if (after) usp.set("after", after);
    return apiFetch<SearchResponse>(`${SEARCH_PREFIX}?${usp.toString()}`, { signal });
  },

  suggest: (prefix: string, size = 10, signal?: AbortSignal) => {
    const usp = new URLSearchParams();
    usp.set("prefix", prefix);
    if (size) usp.set("size", String(size));
    return apiFetch<SuggestResponse>(`${SEARCH_PREFIX}/suggest?${usp.toString()}`, { signal });
  }
};