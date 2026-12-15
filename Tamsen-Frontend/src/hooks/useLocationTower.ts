// src/hooks/useLocationTower.ts
// ─────────────────────────────────────────────────────────────
//  Shared hook used by ALL report pages.
//  Handles: load locations, cascade-reload towers when location
//  changes, default selections, and "All" prefix logic.
// ─────────────────────────────────────────────────────────────
import { useCallback, useEffect, useRef, useState } from 'react';
import { fetchLocations, fetchTowers } from '../service/adminApi';

export interface UseLocationTowerOptions {
  /** Pre-selected location on mount. Defaults to "All". */
  initialLocation?: string;
  /** Pre-selected tower on mount. Defaults to "All". */
  initialTower?: string;
  /** Called whenever location or tower selection changes. */
  onChange?: (location: string, tower: string) => void;
}

export interface UseLocationTowerReturn {
  locations: string[];
  towers: string[];
  location: string;
  tower: string;
  setLocation: (loc: string) => void;
  setTower: (t: string) => void;
  loadingLocations: boolean;
  loadingTowers: boolean;
}

// ── Internal helpers ──────────────────────────────────────────

/**
 * Normalise an array of location/tower strings:
 *  - trim whitespace
 *  - remove empty strings
 *  - deduplicate (case-insensitive key, keep first occurrence)
 *  - sort alphabetically
 *  - always guarantee 'All' is the first entry
 */
function normaliseList(raw: string[]): string[] {
  if (!Array.isArray(raw)) return ['All'];

  const seen  = new Set<string>();
  const clean: string[] = [];

  for (const item of raw) {
    const trimmed = (item ?? '').trim();
    if (!trimmed) continue;
    const key = trimmed.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);
    clean.push(trimmed);
  }

  // Sort alphabetically, but keep 'All' out of the sort
  const withoutAll = clean
    .filter((s) => s.toLowerCase() !== 'all')
    .sort((a, b) => a.localeCompare(b));

  return ['All', ...withoutAll];
}

/**
 * Return true if the value is a real location/tower
 * (i.e. not blank and not the catch-all sentinel "All").
 */
function isSpecific(value: string): boolean {
  return Boolean(value) && value.toLowerCase() !== 'all';
}

// ── Hook ──────────────────────────────────────────────────────

export function useLocationTower(
  options: UseLocationTowerOptions = {},
): UseLocationTowerReturn {
  const { initialLocation = 'All', initialTower = 'All', onChange } = options;

  // Stable ref for onChange so effects don't re-run when the
  // caller re-creates the callback on every render.
  const onChangeRef = useRef(onChange);
  useEffect(() => { onChangeRef.current = onChange; }, [onChange]);

  const [locations,        setLocations]   = useState<string[]>(['All']);
  const [towers,           setTowers]      = useState<string[]>(['All']);
  const [location,         setLocationRaw] = useState<string>(initialLocation);
  const [tower,            setTowerRaw]    = useState<string>(initialTower);
  const [loadingLocations, setLoadingLoc]  = useState(false);
  const [loadingTowers,    setLoadingTow]  = useState(false);

  // Prevent stale updates from aborted requests
  const locationAbortRef = useRef<AbortController | null>(null);
  const towerAbortRef    = useRef<AbortController | null>(null);

  // ── Load locations once on mount ──────────────────────────────
  useEffect(() => {
    if (locationAbortRef.current) locationAbortRef.current.abort();
    const ctrl = new AbortController();
    locationAbortRef.current = ctrl;

    setLoadingLoc(true);

    fetchLocations()
      .then((res) => {
        if (ctrl.signal.aborted) return;

        const list = normaliseList(res?.locations ?? []);
        setLocations(list);

        // Preserve the current selection only if it still exists in the
        // new list; otherwise fall back to the first real location (or 'All').
        setLocationRaw((prev) => {
          if (list.includes(prev)) return prev;
          const firstReal = list.find(isSpecific);
          return firstReal ?? 'All';
        });
      })
      .catch((err) => {
        if (err?.name === 'AbortError' || ctrl.signal.aborted) return;
        // Silent failure — keep the fallback ['All'] list already in state.
        // Do NOT toast here: this fires on every page mount and would
        // spam the user if the locations endpoint is slow or flaky.
        console.warn('[useLocationTower] Failed to load locations:', err?.message);
      })
      .finally(() => {
        if (!ctrl.signal.aborted) setLoadingLoc(false);
      });

    return () => ctrl.abort();
  }, []); // run exactly once on mount

  // ── Reload towers whenever location changes ────────────────────
  const reloadTowers = useCallback((loc: string) => {
    if (towerAbortRef.current) towerAbortRef.current.abort();
    const ctrl = new AbortController();
    towerAbortRef.current = ctrl;

    setLoadingTow(true);

    // Pass the specific location to the backend so it returns only
    // towers for that site.  When "All" is selected we omit the param
    // so the backend returns every tower across all locations.
    const locParam = isSpecific(loc) ? loc : undefined;

    fetchTowers(locParam)
      .then((res) => {
        if (ctrl.signal.aborted) return;

        const list = normaliseList(res?.towers ?? []);
        setTowers(list);

        // Always reset tower to 'All' when the location changes to
        // prevent a stale tower from a previous location being sent.
        setTowerRaw('All');
        onChangeRef.current?.(loc, 'All');
      })
      .catch((err) => {
        if (err?.name === 'AbortError' || ctrl.signal.aborted) return;
        // Silent failure: keep ['All'] as fallback
        console.warn('[useLocationTower] Failed to load towers:', err?.message);
        setTowers(['All']);
        setTowerRaw('All');
      })
      .finally(() => {
        if (!ctrl.signal.aborted) setLoadingTow(false);
      });
  }, []); // stable — uses ref for onChange

  useEffect(() => {
    reloadTowers(location);
    return () => towerAbortRef.current?.abort();
  }, [location, reloadTowers]);

  // ── Public setters ─────────────────────────────────────────────
  const setLocation = useCallback((loc: string) => {
    // Normalise: treat empty string as 'All'
    const safe = loc?.trim() || 'All';
    setLocationRaw(safe);
    // Tower reload is triggered automatically by the useEffect above.
  }, []);

  const setTower = useCallback(
    (t: string) => {
      const safe = t?.trim() || 'All';
      setTowerRaw(safe);
      onChangeRef.current?.(location, safe);
    },
    [location],
  );

  return {
    locations,
    towers,
    location,
    tower,
    setLocation,
    setTower,
    loadingLocations,
    loadingTowers,
  };
}