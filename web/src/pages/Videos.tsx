import { useCallback, useEffect, useRef, useState } from 'react';
import { AlertCircle, Heart, MessageCircle, Play, RefreshCw, Star, X } from 'lucide-react';
import { useApp } from '../store';
import { api, withFileToken } from '../api';
import { Btn, Empty, Modal, PageHead, Tag } from '../components/UI';
import { formatSize } from '../utils';

interface VideoItem {
  id: string;
  video: string;
  videoh?: string;
  desc: string;
  nickname: string;
  type: string;
  size?: number;
  likes: number;
  favorites: number;
  comments: number;
  liked: boolean;
  favorited: boolean;
  views?: number;
}

interface VideoComment {
  id: string;
  userId: string;
  name: string;
  content: string;
  parentId?: string | null;
  createdAt: string;
}

type PlayerStatus = 'loading' | 'ready' | 'error';

const LOAD_TIMEOUT_MS = 20_000;

function VideoPlayer({
  video,
  active,
  near,
  preload,
  onActivate
}: {
  video: VideoItem;
  active: boolean;
  near: boolean;
  preload: 'auto' | 'metadata' | 'none';
  onActivate: (id: string) => void;
}) {
  const elementRef = useRef<HTMLVideoElement>(null);
  const watchdogRef = useRef<number | null>(null);
  const playTokenRef = useRef(0);
  const playPendingRef = useRef(false);
  const autoRetryRef = useRef(0);
  const resumeAtRef = useRef(0);
  const activeRef = useRef(active);
  const userPausedRef = useRef(false);
  const autoBlockedRef = useRef(false);
  const reloadingRef = useRef(false);
  const [retrySrc, setRetrySrc] = useState('');
  const [status, setStatus] = useState<PlayerStatus>('loading');
  const [buffering, setBuffering] = useState(true);
  const [needsGesture, setNeedsGesture] = useState(false);
  const [paused, setPaused] = useState(true);
  const [muted, setMuted] = useState(false);
  const [errorText, setErrorText] = useState('');

  activeRef.current = active;

  function clearWatchdog() {
    if (watchdogRef.current !== null) {
      window.clearTimeout(watchdogRef.current);
      watchdogRef.current = null;
    }
  }

  function reload(manual = false) {
    const element = elementRef.current;
    if (!element || !video.video) return;
    clearWatchdog();
    playTokenRef.current += 1;
    playPendingRef.current = false;
    if (manual) autoRetryRef.current = 0;
    if (element.currentTime > 1) resumeAtRef.current = element.currentTime;

    const authenticatedSrc = withFileToken(video.video);
    const separator = authenticatedSrc.includes('?') ? '&' : '?';
    const nextSrc = `${authenticatedSrc}${separator}_wepo_retry=${Date.now()}`;
    setRetrySrc(nextSrc);
    setStatus('loading');
    setBuffering(true);
    setNeedsGesture(false);
    setErrorText('');
    autoBlockedRef.current = false;
    userPausedRef.current = false;
    reloadingRef.current = true;

    element.pause();
    element.src = nextSrc;
    element.load();
    if (activeRef.current) {
      armWatchdog();
      if (manual) void attemptPlay(true);
    }
  }

  function armWatchdog() {
    if (watchdogRef.current !== null || !activeRef.current) return;
    watchdogRef.current = window.setTimeout(() => {
      const element = elementRef.current;
      if (!activeRef.current || !element) return;
      watchdogRef.current = null;
      if (autoRetryRef.current < 1) {
        autoRetryRef.current += 1;
        reload(false);
        return;
      }
      setStatus('error');
      setBuffering(false);
      setNeedsGesture(false);
      setPaused(true);
      setErrorText('加载超时。请检查网络后重试，或稍后换一批。');
    }, LOAD_TIMEOUT_MS);
  }

  async function attemptPlay(gesture = false) {
    const element = elementRef.current;
    if (!element || (status === 'error' && !gesture)) return;
    if (gesture) {
      autoBlockedRef.current = false;
      userPausedRef.current = false;
      reloadingRef.current = false;
      if (element.muted) {
        element.muted = false;
        setMuted(false);
      }
    } else if (!activeRef.current || autoBlockedRef.current || playPendingRef.current) {
      return;
    }

    const token = ++playTokenRef.current;
    playPendingRef.current = true;
    try {
      await element.play();
      if (token !== playTokenRef.current) return;
      clearWatchdog();
      setPaused(false);
      setNeedsGesture(false);
    } catch (error: any) {
      if (token !== playTokenRef.current || error?.name === 'AbortError') return;
      if (error?.name === 'NotAllowedError') {
        if (!gesture && !element.muted) {
          element.muted = true;
          setMuted(true);
          try {
            await element.play();
            if (token !== playTokenRef.current) return;
            clearWatchdog();
            setPaused(false);
            setNeedsGesture(false);
            return;
          } catch (mutedError: any) {
            if (token !== playTokenRef.current || mutedError?.name === 'AbortError') return;
          }
        }
        autoBlockedRef.current = true;
        clearWatchdog();
        setNeedsGesture(true);
        setPaused(true);
      } else if (error?.name === 'NotSupportedError') {
        clearWatchdog();
        setStatus('error');
        setBuffering(false);
        setErrorText('当前浏览器无法解码这个视频源，请重试或换一批。');
      }
    } finally {
      if (token === playTokenRef.current) playPendingRef.current = false;
    }
  }

  useEffect(() => {
    const element = elementRef.current;
    activeRef.current = active;
    if (!element) return;

    if (!active) {
      element.pause();
      clearWatchdog();
      return;
    }

    userPausedRef.current = false;
    autoBlockedRef.current = false;
    setNeedsGesture(false);
    if (element.readyState < 2 && !element.error) {
      setStatus('loading');
      setBuffering(true);
    }
    if (!element.error && status !== 'error') {
      armWatchdog();
      void attemptPlay(false);
    }

    return () => {
      playTokenRef.current += 1;
      playPendingRef.current = false;
      clearWatchdog();
    };
    // active 是播放切换的唯一依赖；视频事件负责后续 loaded/canplay 恢复。
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [active]);

  useEffect(() => () => clearWatchdog(), []);

  if (!near) {
    return (
      <div className="video-frame-web video-frame-parked" data-video-id={video.id}>
        <span><Play size={18} /> 滑到此处加载</span>
      </div>
    );
  }

  const showPlay = status !== 'error' && !playPendingRef.current && (
    needsGesture || (!buffering && paused && (active || status === 'ready'))
  );
  const showSpinner = status !== 'error' && !needsGesture && (status === 'loading' || buffering);

  return (
    <div
      className="video-frame-web"
      data-video-id={video.id}
      data-active={active ? 'true' : 'false'}
      data-playback-state={status}
      data-buffering={buffering ? 'true' : 'false'}
    >
      <video
        ref={elementRef}
        src={retrySrc || withFileToken(video.video)}
        controls={active}
        playsInline
        loop
        preload={preload}
        aria-label={`${video.nickname || '维科视频'}：${video.desc || '视频'}`}
        onLoadStart={() => {
          setStatus('loading');
          setErrorText('');
          setBuffering(true);
          if (activeRef.current) armWatchdog();
        }}
        onLoadedMetadata={(event) => {
          const element = event.currentTarget;
          if (resumeAtRef.current > 1 && Number.isFinite(element.duration)) {
            try {
              if (resumeAtRef.current < element.duration) element.currentTime = resumeAtRef.current;
            } catch {
              /* 某些视频源不允许设置 currentTime，忽略即可。 */
            }
          }
          resumeAtRef.current = 0;
          if (!activeRef.current) {
            clearWatchdog();
            setStatus('ready');
            setBuffering(false);
          }
        }}
        onLoadedData={(event) => {
          clearWatchdog();
          setStatus('ready');
          setBuffering(false);
          if (activeRef.current && event.currentTarget.paused && !userPausedRef.current) {
            void attemptPlay(false);
          }
        }}
        onCanPlay={(event) => {
          const element = event.currentTarget;
          clearWatchdog();
          setStatus('ready');
          setBuffering(false);
          if (activeRef.current && element.paused && !userPausedRef.current && !autoBlockedRef.current) {
            void attemptPlay(false);
          }
        }}
        onPlaying={() => {
          clearWatchdog();
          reloadingRef.current = false;
          userPausedRef.current = false;
          setStatus('ready');
          setBuffering(false);
          setPaused(false);
          setNeedsGesture(false);
        }}
        onWaiting={() => {
          setBuffering(true);
          if (activeRef.current && !autoBlockedRef.current && !userPausedRef.current) armWatchdog();
        }}
        onStalled={() => {
          setBuffering(true);
          if (activeRef.current && !autoBlockedRef.current && !userPausedRef.current) armWatchdog();
        }}
        onPause={(event) => {
          setPaused(true);
          if (reloadingRef.current) return;
          if (activeRef.current && !event.currentTarget.ended) {
            userPausedRef.current = true;
            clearWatchdog();
          }
        }}
        onVolumeChange={(event) => setMuted(event.currentTarget.muted)}
        onError={() => {
          clearWatchdog();
          reloadingRef.current = false;
          playTokenRef.current += 1;
          playPendingRef.current = false;
          setStatus('error');
          setBuffering(false);
          setNeedsGesture(false);
          setPaused(true);
          setErrorText('视频源加载失败。可单独重试，不会重置整个视频列表。');
        }}
      />

      {showSpinner ? (
        <div className="video-loading-state" role="status" aria-live="polite">
          <RefreshCw className="spin" size={26} />
          <span>{status === 'ready' ? '缓冲中' : '视频加载中'}</span>
        </div>
      ) : null}

      {status === 'error' ? (
        <div className="video-error-state" role="alert">
          <div className="video-error-panel">
            <AlertCircle size={26} />
            <strong>视频暂时无法播放</strong>
            <p>{errorText}</p>
            <button type="button" onClick={(event) => {
              event.stopPropagation();
              activeRef.current = true;
              onActivate(video.id);
              reload(true);
            }}>
              <RefreshCw size={15} /> 重试
            </button>
          </div>
        </div>
      ) : null}

      {showPlay ? (
        <div className="video-play-layer">
          <button
            type="button"
            className="video-play-button"
            aria-label={active ? '播放视频' : '切换并播放视频'}
            onClick={(event) => {
              event.stopPropagation();
              activeRef.current = true;
              onActivate(video.id);
              if (needsGesture) reload(true);
              else void attemptPlay(true);
            }}
          >
            <Play size={25} fill="currentColor" />
            <span>{needsGesture ? '点击播放' : '播放视频'}</span>
          </button>
        </div>
      ) : null}

      {active && muted && status !== 'error' && !needsGesture ? (
        <button
          type="button"
          className="video-sound-button"
          onClick={(event) => {
            event.stopPropagation();
            const element = elementRef.current;
            if (!element) return;
            element.muted = false;
            setMuted(false);
            void attemptPlay(true);
          }}
        >
          开启声音
        </button>
      ) : null}
    </div>
  );
}

export default function Videos() {
  const { me, toast } = useApp();
  const [videos, setVideos] = useState<VideoItem[]>([]);
  const [activeId, setActiveId] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadingMore, setLoadingMore] = useState(false);
  const [feedError, setFeedError] = useState('');
  const [mine, setMine] = useState<'like' | 'favorite' | null>(null);
  const [mineItems, setMineItems] = useState<VideoItem[]>([]);
  const [commentsOpen, setCommentsOpen] = useState(false);
  const [commentsVideoId, setCommentsVideoId] = useState<string | null>(null);
  const [comments, setComments] = useState<VideoComment[]>([]);
  const [commentText, setCommentText] = useState('');
  const [replyTo, setReplyTo] = useState<VideoComment | null>(null);
  const feedRef = useRef<HTMLDivElement>(null);
  const articleRefs = useRef<Record<string, HTMLElement | null>>({});
  const videosRef = useRef<VideoItem[]>([]);
  const activeIdRef = useRef<string | null>(null);
  const busyRef = useRef(false);
  const mountedRef = useRef(true);
  const pendingScrollIdRef = useRef<string | null>(null);
  const prefetchKeyRef = useRef('');
  const failedLoadResetRef = useRef(false);

  activeIdRef.current = activeId;
  const activeIndex = videos.findIndex((video) => video.id === activeId);
  const commentVideo = videos.find((video) => video.id === commentsVideoId) || null;
  const idsKey = videos.map((video) => video.id).join('|');

  useEffect(() => {
    videosRef.current = videos;
  }, [videos]);

  const load = useCallback(async (reset = false) => {
    if (busyRef.current) return;
    busyRef.current = true;
    const shouldScrollToStart = reset && videosRef.current.length > 0;
    if (reset) {
      prefetchKeyRef.current = '';
      setLoading(true);
    } else {
      setLoadingMore(true);
    }
    setFeedError('');

    try {
      const exclude = reset ? [] : videosRef.current.map((video) => video.id);
      const result = await api.get<{ videos: VideoItem[] }>(
        `/api/videos/feed?limit=8&exclude=${encodeURIComponent(exclude.join(','))}`
      );
      if (!mountedRef.current) return;

      const incoming = Array.isArray(result.videos) ? result.videos : [];
      setVideos((previous) => {
        const base = reset ? [] : previous;
        const seen = new Set(base.map((video) => video.id));
        const additions: VideoItem[] = [];
        for (const video of incoming) {
          if (!video?.id || seen.has(video.id)) continue;
          seen.add(video.id);
          additions.push(video);
        }
        return [...base, ...additions];
      });

      if (reset) {
        const firstId = incoming.find((video, index) => (
          Boolean(video?.id) && incoming.findIndex((item) => item.id === video.id) === index
        ))?.id || null;
        if (shouldScrollToStart && firstId) pendingScrollIdRef.current = firstId;
        setActiveId(firstId);
      } else {
        setActiveId((previous) => previous || incoming[0]?.id || null);
      }
    } catch (error: any) {
      if (!mountedRef.current) return;
      const message = error?.message || '视频列表加载失败';
      failedLoadResetRef.current = reset;
      setFeedError(message);
      if (reset && videosRef.current.length > 0) toast('视频加载失败', message, 'danger');
    } finally {
      busyRef.current = false;
      if (mountedRef.current) {
        setLoading(false);
        setLoadingMore(false);
      }
    }
  }, [toast]);

  useEffect(() => {
    mountedRef.current = true;
    if (videosRef.current.length === 0 && !busyRef.current) void load(true);
    return () => {
      mountedRef.current = false;
    };
  }, [load]);

  // 根据滚动容器的几何中心选择 activeId；IntersectionObserver 负责在布局和
  // 新卡片进入视口时触发重算，rAF 合并高频 scroll 事件。
  useEffect(() => {
    const feed = feedRef.current;
    if (!feed) return;
    const root = feed.closest('.shell-content') as HTMLElement | null;
    root?.classList.add('video-scroll-root');
    let frame = 0;
    let settleTimer: number | undefined;

    const updateActive = () => {
      frame = 0;
      const rootRect = root?.getBoundingClientRect();
      const top = rootRect?.top ?? 0;
      const bottom = rootRect?.bottom ?? window.innerHeight;
      const rootHeight = rootRect?.height ?? window.innerHeight;
      const rootWidth = rootRect?.width ?? window.innerWidth;
      const isMobile = window.matchMedia('(max-width: 760px)').matches;
      const navClearance = isMobile ? Math.min(84, rootHeight * 0.22) : 0;
      const centerY = top + (rootHeight - navClearance) / 2;
      const centerX = (rootRect?.left ?? 0) + rootWidth / 2;
      const visibleTop = top + 4;
      const visibleBottom = bottom - navClearance;
      const scores: Record<string, number> = {};
      let bestId: string | null = null;
      let bestScore = Number.POSITIVE_INFINITY;

      Object.entries(articleRefs.current).forEach(([id, element]) => {
        if (!element) return;
        const rect = element.getBoundingClientRect();
        if (rect.bottom < visibleTop || rect.top > visibleBottom || rect.width === 0) return;
        const cardCenterY = rect.top + rect.height / 2;
        const cardCenterX = rect.left + rect.width / 2;
        const score = Math.abs(cardCenterY - centerY) + Math.abs(cardCenterX - centerX) * 0.12;
        scores[id] = score;
        if (score < bestScore) {
          bestScore = score;
          bestId = id;
        }
      });

      const currentId = activeIdRef.current;
      if (currentId && scores[currentId] !== undefined && scores[currentId] <= bestScore + 24) {
        bestId = currentId;
      }
      if (bestId) setActiveId((previous) => previous === bestId ? previous : bestId);
    };

    const schedule = () => {
      if (frame) return;
      frame = window.requestAnimationFrame(updateActive);
    };

    const observer = 'IntersectionObserver' in window
      ? new IntersectionObserver(schedule, { root, threshold: [0, 0.2, 0.5, 1] })
      : null;
    Object.values(articleRefs.current).forEach((element) => {
      if (element) observer?.observe(element);
    });

    const scrollTarget: EventTarget = root || window;
    scrollTarget.addEventListener('scroll', schedule, { passive: true });
    window.addEventListener('resize', schedule);
    schedule();
    settleTimer = window.setTimeout(schedule, 280);

    return () => {
      if (frame) window.cancelAnimationFrame(frame);
      if (settleTimer !== undefined) window.clearTimeout(settleTimer);
      observer?.disconnect();
      scrollTarget.removeEventListener('scroll', schedule);
      window.removeEventListener('resize', schedule);
      root?.classList.remove('video-scroll-root');
    };
  }, [idsKey]);

  useEffect(() => {
    if (activeIndex < 0 || videos.length === 0 || activeIndex < videos.length - 2) return;
    const key = `${activeId}:${videos.length}`;
    if (prefetchKeyRef.current === key || busyRef.current) return;
    prefetchKeyRef.current = key;
    void load(false);
  }, [activeIndex, activeId, videos.length, loadingMore, load]);

  useEffect(() => {
    const id = pendingScrollIdRef.current;
    if (!id) return;
    const element = articleRefs.current[id];
    if (!element) return;
    pendingScrollIdRef.current = null;
    const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    element.scrollIntoView({ behavior: reduceMotion ? 'auto' : 'smooth', block: 'center', inline: 'nearest' });
  }, [videos, activeId]);

  const activate = useCallback((id: string) => {
    setActiveId(id);
  }, []);

  const toggle = async (video: VideoItem, kind: 'like' | 'favorite') => {
    try {
      const result = await api.post<any>(`/api/videos/${video.id}/${kind}`);
      setVideos((previous) => previous.map((item) => item.id === video.id ? {
        ...item,
        liked: kind === 'like' ? result.liked : item.liked,
        likes: kind === 'like' ? result.likes : item.likes,
        favorited: kind === 'favorite' ? result.favorited : item.favorited,
        favorites: kind === 'favorite' ? result.favorites : item.favorites
      } : item));
    } catch (error: any) {
      toast('操作失败', error.message, 'danger');
    }
  };

  const openMine = async (kind: 'like' | 'favorite') => {
    try {
      const result = await api.get<{ videos: VideoItem[] }>(`/api/videos/mine?kind=${kind}`);
      setMineItems(result.videos);
      setMine(kind);
    } catch (error: any) {
      toast('加载失败', error.message, 'danger');
    }
  };

  const openComments = async (video: VideoItem) => {
    setCommentsVideoId(video.id);
    setCommentsOpen(true);
    setReplyTo(null);
    try {
      const result = await api.get<{ comments: VideoComment[] }>(`/api/videos/${video.id}/comments`);
      setComments(result.comments);
    } catch (error: any) {
      toast('评论加载失败', error.message, 'danger');
    }
  };

  const sendComment = async () => {
    if (!commentVideo || !commentText.trim()) return;
    try {
      const result = await api.post<{ comment: VideoComment; count: number }>(
        `/api/videos/${commentVideo.id}/comments`,
        { content: commentText.trim(), parentId: replyTo?.id || null }
      );
      setComments((previous) => [...previous, result.comment]);
      setCommentText('');
      setReplyTo(null);
      setVideos((previous) => previous.map((video) => video.id === commentVideo.id ? { ...video, comments: result.count } : video));
    } catch (error: any) {
      toast('评论失败', error.message, 'danger');
    }
  };

  const removeComment = async (comment: VideoComment) => {
    if (!commentVideo) return;
    if (!window.confirm('确定删除这条评论及其回复？')) return;
    try {
      const result = await api.del<{ count: number }>(`/api/videos/${commentVideo.id}/comments/${comment.id}`);
      setComments((previous) => previous.filter((item) => item.id !== comment.id && item.parentId !== comment.id));
      setVideos((previous) => previous.map((video) => video.id === commentVideo.id ? { ...video, comments: result.count } : video));
    } catch (error: any) {
      toast('删除失败', error.message, 'danger');
    }
  };

  const playMine = (video: VideoItem) => {
    const existing = videos.some((item) => item.id === video.id);
    if (!existing) {
      setVideos((previous) => previous.some((item) => item.id === video.id) ? previous : [video, ...previous]);
    }
    pendingScrollIdRef.current = video.id;
    setActiveId(video.id);
    setMine(null);
  };

  return (
    <div className="page videos-page">
      <PageHead
        index="07 / VIDEO"
        title="维科视频"
        desc="协会精选短视频，支持点赞、收藏、评论回复与分享。内容由服务端视频池统一分发。"
        actions={
          <>
            <Btn size="sm" variant="quiet" icon={<Heart size={14} />} onClick={() => openMine('like')}>我点赞的</Btn>
            <Btn size="sm" variant="quiet" icon={<Star size={14} />} onClick={() => openMine('favorite')}>我收藏的</Btn>
            <Btn
              size="sm"
              variant="primary"
              icon={<RefreshCw size={14} className={loading ? 'spin' : undefined} />}
              disabled={loading || loadingMore}
              onClick={() => load(true)}
            >
              换一批
            </Btn>
          </>
        }
      />
      {loading && videos.length === 0 ? <Empty title="正在准备视频" desc="首次加载需要从视频池获取内容" /> : null}
      {!loading && videos.length === 0 ? (
        <div className="video-feed-state">
          <Empty
            title={feedError ? '视频加载失败' : '暂无视频'}
            desc={feedError || '请稍后刷新重试'}
          />
          <Btn size="sm" variant="primary" onClick={() => load(true)}><RefreshCw size={14} /> 重新加载</Btn>
        </div>
      ) : null}
      <div className="video-feed-web" ref={feedRef}>
        {videos.map((video, index) => {
          const active = video.id === activeId;
          const near = activeIndex < 0 ? index === 0 : Math.abs(index - activeIndex) <= 1;
          const preload = active
            ? 'auto'
            : index === activeIndex + 1 || (activeIndex < 0 && index === 0) ? 'metadata' : 'none';
          return (
            <article
              key={video.id}
              ref={(element) => {
                if (element) articleRefs.current[video.id] = element;
                else delete articleRefs.current[video.id];
              }}
              className={`video-card-web${active ? ' active' : ''}`}
              data-video-id={video.id}
              data-active={active ? 'true' : 'false'}
              onClick={(event) => {
                if ((event.target as HTMLElement).closest('button, a, input')) return;
                activate(video.id);
              }}
            >
              <VideoPlayer video={video} active={active} near={near} preload={preload} onActivate={activate} />
              <div className="video-info-web">
                <span className="eyebrow">WEPO VIDEO / {video.type || '精选'}</span>
                <h3>@{video.nickname || '维科视频'}</h3>
                <p>{video.desc}</p>
                <div className="video-actions-web">
                  <button
                    type="button"
                    className={video.liked ? 'liked' : ''}
                    aria-pressed={video.liked}
                    onClick={(event) => { event.stopPropagation(); void toggle(video, 'like'); }}
                  >
                    <Heart size={18} fill={video.liked ? 'currentColor' : 'none'} /> {video.likes}
                  </button>
                  <button
                    type="button"
                    className={video.favorited ? 'favorited' : ''}
                    aria-pressed={video.favorited}
                    onClick={(event) => { event.stopPropagation(); void toggle(video, 'favorite'); }}
                  >
                    <Star size={18} fill={video.favorited ? 'currentColor' : 'none'} /> {video.favorites}
                  </button>
                  <button type="button" onClick={(event) => { event.stopPropagation(); void openComments(video); }}>
                    <MessageCircle size={18} /> {video.comments}
                  </button>
                  <Tag tone="neutral">{formatSize(video.size || 0)}</Tag>
                </div>
              </div>
            </article>
          );
        })}
      </div>

      {videos.length > 0 && loadingMore ? (
        <div className="video-feed-more" role="status">
          <RefreshCw className="spin" size={15} /> 正在加载更多视频
        </div>
      ) : null}
      {videos.length > 0 && feedError ? (
        <div className="video-feed-more error" role="alert">
          <span>视频列表加载失败：{feedError}</span>
          <button type="button" onClick={() => load(failedLoadResetRef.current)}><RefreshCw size={14} /> 重试</button>
        </div>
      ) : null}

      <Modal open={Boolean(mine)} onClose={() => setMine(null)} title={mine === 'like' ? '我点赞的视频' : '我收藏的视频'}>
        {mineItems.length === 0 ? <Empty title="还没有内容" desc="点赞或收藏后会出现在这里" /> : (
          <div className="video-mine-list">
            {mineItems.map((video) => (
              <button key={video.id} onClick={() => playMine(video)}>
                <Play size={16} />
                <span>
                  <strong>{video.desc || video.nickname}</strong>
                  <small>@{video.nickname} · {video.likes} 赞</small>
                </span>
              </button>
            ))}
          </div>
        )}
      </Modal>

      <Modal open={commentsOpen} onClose={() => setCommentsOpen(false)} title={`评论 ${comments.length}`}>
        {commentVideo ? <p className="video-comment-target">@{commentVideo.nickname} · {commentVideo.desc}</p> : null}
        <div className="video-comments-web">
          {comments.length === 0 ? <Empty title="还没有评论" desc="来说两句吧" /> : comments.map((comment) => (
            <div key={comment.id} className={`video-comment-row${comment.parentId ? ' reply' : ''}`}>
              <strong>{comment.name}</strong>
              <p>{comment.content}</p>
              <div>
                <button onClick={() => setReplyTo(comment)}>回复</button>
                {me && (comment.userId === me.id || me.role === 'admin') ? (
                  <button className="danger" onClick={() => removeComment(comment)}>删除</button>
                ) : null}
              </div>
            </div>
          ))}
        </div>
        {replyTo ? (
          <div className="video-reply-target">
            回复 @{replyTo.name}
            <button onClick={() => setReplyTo(null)}><X size={13} /></button>
          </div>
        ) : null}
        <div className="video-comment-compose">
          <input
            value={commentText}
            maxLength={300}
            onChange={(event) => setCommentText(event.target.value)}
            placeholder="友善评论，理性发言"
            onKeyDown={(event) => { if (event.key === 'Enter') void sendComment(); }}
          />
          <Btn size="sm" variant="primary" disabled={!commentText.trim()} onClick={() => void sendComment()}>发送</Btn>
        </div>
      </Modal>
    </div>
  );
}
