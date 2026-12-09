import { useState, type ImgHTMLAttributes, type MouseEvent } from 'react';

/** 内容图片统一的加载/失败状态；保留原有 className 与布局。 */
export default function SmartImage({
  src,
  alt,
  onClick,
  onLoad,
  onError,
  ...props
}: ImgHTMLAttributes<HTMLImageElement>) {
  const [loading, setLoading] = useState(true);
  const [failed, setFailed] = useState(false);
  const [retry, setRetry] = useState(0);

  const retrySrc = (() => {
    if (!src || retry === 0) return src;
    const separator = src.includes('?') ? '&' : '?';
    return `${src}${separator}retry=${retry}`;
  })();

  const handleClick = (event: MouseEvent<HTMLImageElement>) => {
    if (failed) {
      event.preventDefault();
      setFailed(false);
      setLoading(true);
      setRetry((value) => value + 1);
      return;
    }
    onClick?.(event);
  };

  return (
    <img
      {...props}
      src={retrySrc}
      alt={failed ? `${alt || '图片'} · 加载失败，点击重试` : alt}
      className={`${props.className || ''} smart-image`.trim()}
      data-loading={loading && !failed ? 'true' : 'false'}
      data-error={failed ? 'true' : 'false'}
      title={failed ? '加载失败，点击重试' : props.title}
      onClick={handleClick}
      onLoad={(event) => {
        setLoading(false);
        setFailed(false);
        onLoad?.(event);
      }}
      onError={(event) => {
        setLoading(false);
        setFailed(true);
        onError?.(event);
      }}
    />
  );
}
