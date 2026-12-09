import { useEffect, useRef, useState } from 'react';
import { Pause, Play } from 'lucide-react';

const WAVE = [6, 11, 15, 8, 13, 18, 10, 7, 14, 9, 16, 11, 6, 12, 15, 8, 10, 6];

export default function VoicePlayer({ url, duration }: { url: string; duration: number }) {
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const [playing, setPlaying] = useState(false);
  const [current, setCurrent] = useState(0);
  const [total, setTotal] = useState(duration);

  useEffect(() => {
    const audio = audioRef.current;
    if (!audio) return;
    const onTime = () => setCurrent(audio.currentTime);
    const onMeta = () => {
      if (Number.isFinite(audio.duration) && audio.duration > 0) setTotal(audio.duration);
    };
    const onEnd = () => {
      setPlaying(false);
      setCurrent(0);
      audio.currentTime = 0;
    };
    audio.addEventListener('timeupdate', onTime);
    audio.addEventListener('loadedmetadata', onMeta);
    audio.addEventListener('ended', onEnd);
    return () => {
      audio.removeEventListener('timeupdate', onTime);
      audio.removeEventListener('loadedmetadata', onMeta);
      audio.removeEventListener('ended', onEnd);
    };
  }, [url]);

  useEffect(() => {
    const audio = audioRef.current;
    if (!audio) return;
    if (playing) {
      audio.play().catch(() => setPlaying(false));
    } else {
      audio.pause();
    }
  }, [playing]);

  const progress = total > 0 ? Math.min(1, current / total) : 0;

  return (
    <span className="voice-player">
      <audio ref={audioRef} src={url} preload="metadata" />
      <button
        type="button"
        className="voice-play"
        aria-label={playing ? '暂停语音' : '播放语音'}
        onClick={() => setPlaying((prev) => !prev)}
      >
        {playing ? <Pause size={11} fill="currentColor" /> : <Play size={11} fill="currentColor" />}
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
      <span className="voice-duration">{Math.round(total)}″</span>
    </span>
  );
}
