import { useEffect, useRef, useState } from 'react';
import { Pause, Play, RotateCw } from 'lucide-react';

const WAVE = [6, 11, 15, 8, 13, 18, 10, 7, 14, 9, 16, 11, 6, 12, 15, 8, 10, 6];

export default function VoicePlayer({ url, duration }: { url: string; duration: number }) {
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const [playing, setPlaying] = useState(false);
  const [current, setCurrent] = useState(0);
  const [total, setTotal] = useState(duration);
  const [failed, setFailed] = useState(false);
  const [loading, setLoading] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const finalSrc = attempt > 0 ? `${url}${url.includes('?') ? '&' : '?'}retry=${attempt}` : url;

  useEffect(() => {
    setPlaying(false);
    setCurrent(0);
    setFailed(false);
    setLoading(false);
    setTotal(duration);
  }, [url, duration]);

  useEffect(() => {
    const audio = audioRef.current;
    if (!audio) return;
    try {
      audio.load();
    } catch {
      /* ignore */
    }
  }, [finalSrc]);

  const togglePlay = async () => {
    const audio = audioRef.current;
    if (!audio) return;
    if (failed) {
      setFailed(false);
      setAttempt((value) => value + 1);
      return;
    }
    if (playing) {
      audio.pause();
      setPlaying(false);
      return;
    }
    setLoading(true);
    try {
      if (audio.readyState < 2) audio.load();
      await audio.play();
      setPlaying(true);
    } catch {
      // 某些移动端浏览器在异步状态更新后会丢失用户手势，这里同步重试一次
      try {
        audio.currentTime = 0;
        await audio.play();
        setPlaying(true);
      } catch {
        setFailed(true);
        setPlaying(false);
      }
    } finally {
      setLoading(false);
    }
  };

  const progress = total > 0 ? Math.min(1, current / total) : 0;

  return (
    <span className={`voice-player${failed ? ' is-failed' : ''}`}>
      <audio
        ref={audioRef}
        src={finalSrc}
        preload="auto"
        playsInline
        onTimeUpdate={(event) => setCurrent(event.currentTarget.currentTime)}
        onLoadedMetadata={(event) => {
          const value = event.currentTarget.duration;
          if (Number.isFinite(value) && value > 0) setTotal(value);
        }}
        onEnded={(event) => {
          setPlaying(false);
          setCurrent(0);
          event.currentTarget.currentTime = 0;
        }}
        onError={() => {
          setPlaying(false);
          setLoading(false);
          setFailed(true);
        }}
      />
      <button
        type="button"
        className="voice-play"
        aria-label={failed ? '播放失败，点击重试' : playing ? '暂停语音' : '播放语音'}
        title={failed ? '播放失败，点击重试' : playing ? '暂停' : '播放'}
        onClick={() => void togglePlay()}
      >
        {failed ? (
          <RotateCw size={13} />
        ) : playing ? (
          <Pause size={12} fill="currentColor" />
        ) : (
          <Play size={12} fill="currentColor" />
        )}
      </button>
      <button
        type="button"
        className="voice-track"
        aria-label="语音进度"
        onClick={(event) => {
          const audio = audioRef.current;
          if (!audio || !total) return;
          const rect = event.currentTarget.getBoundingClientRect();
          const ratio = Math.min(1, Math.max(0, (event.clientX - rect.left) / rect.width));
          audio.currentTime = ratio * total;
          setCurrent(audio.currentTime);
        }}
      >
        <span className="voice-wave">
          {WAVE.map((height, index) => (
            <i key={index} style={{ height }} />
          ))}
        </span>
        <span
          className="voice-wave voice-wave-done"
          aria-hidden="true"
          style={{ clipPath: `inset(0 ${(1 - progress) * 100}% 0 0)` }}
        >
          {WAVE.map((height, index) => (
            <i key={index} style={{ height }} />
          ))}
        </span>
      </button>
      <span className="voice-duration">
        {failed ? '播放失败' : loading ? '加载中…' : `${Math.round(total)}″`}
      </span>
    </span>
  );
}
