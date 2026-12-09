import { useEffect, useRef, useState } from 'react';
import { ChevronLeft, ChevronRight, Download, RotateCcw, X, ZoomIn, ZoomOut } from 'lucide-react';
import { downloadFileUrl, withFileToken } from '../api';

export interface ViewerImage {
  src: string;
  alt?: string;
}

export function ImageViewer({
  images,
  index,
  onClose
}: {
  images: ViewerImage[];
  index: number;
  onClose: () => void;
}) {
  const safeImages = images.length > 0 ? images : [{ src: '', alt: '' }];
  const [current, setCurrent] = useState(Math.min(Math.max(index, 0), safeImages.length - 1));
  const [scale, setScale] = useState(1);
  const [offset, setOffset] = useState({ x: 0, y: 0 });
  const dragRef = useRef<{ x: number; y: number; ox: number; oy: number } | null>(null);
  const image = safeImages[current];

  const reset = () => {
    setScale(1);
    setOffset({ x: 0, y: 0 });
  };

  useEffect(() => {
    reset();
  }, [current]);

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose();
      else if (event.key === '+' || event.key === '=') setScale((value) => Math.min(4, value + 0.25));
      else if (event.key === '-') setScale((value) => Math.max(1, value - 0.25));
      else if (event.key === '0') reset();
      else if (event.key === 'ArrowLeft' && safeImages.length > 1) {
        setCurrent((value) => (value - 1 + safeImages.length) % safeImages.length);
      } else if (event.key === 'ArrowRight' && safeImages.length > 1) {
        setCurrent((value) => (value + 1) % safeImages.length);
      }
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [safeImages.length, onClose]);

  return (
    <div
      className="image-viewer"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
    >
      <div className="image-viewer-toolbar">
        <span className="image-viewer-count">
          {current + 1} / {safeImages.length}
          {image.alt ? ` · ${image.alt}` : ''}
        </span>
        <div className="image-viewer-actions">
          <button className="icon-btn" title="缩小" onClick={() => setScale((value) => Math.max(1, value - 0.25))}>
            <ZoomOut size={16} />
          </button>
          <button className="icon-btn" title="重置" onClick={reset}>
            <RotateCcw size={15} />
          </button>
          <button className="icon-btn" title="放大" onClick={() => setScale((value) => Math.min(4, value + 0.25))}>
            <ZoomIn size={16} />
          </button>
          <a
            className="icon-btn"
            title="下载"
            href={downloadFileUrl(image.src)}
            download={image.alt || 'image'}
          >
            <Download size={16} />
          </a>
          <button className="icon-btn" title="关闭" onClick={onClose}>
            <X size={18} />
          </button>
        </div>
      </div>

      <div
        className="image-viewer-stage"
        onWheel={(event) => {
          event.preventDefault();
          setScale((value) => Math.min(4, Math.max(1, value + (event.deltaY < 0 ? 0.2 : -0.2))));
        }}
        onPointerDown={(event) => {
          if (scale <= 1) return;
          dragRef.current = { x: event.clientX, y: event.clientY, ox: offset.x, oy: offset.y };
          event.currentTarget.setPointerCapture(event.pointerId);
        }}
        onPointerMove={(event) => {
          const drag = dragRef.current;
          if (!drag) return;
          setOffset({ x: drag.ox + event.clientX - drag.x, y: drag.oy + event.clientY - drag.y });
        }}
        onPointerUp={() => {
          dragRef.current = null;
        }}
        onPointerCancel={() => {
          dragRef.current = null;
        }}
      >
        {safeImages.length > 1 ? (
          <button
            className="image-viewer-nav prev"
            title="上一张"
            onClick={() => setCurrent((value) => (value - 1 + safeImages.length) % safeImages.length)}
          >
            <ChevronLeft size={26} />
          </button>
        ) : null}
        <img
          className="image-viewer-img"
          src={withFileToken(image.src)}
          alt={image.alt || '图片'}
          draggable={false}
          style={{
            transform: `translate(${offset.x}px, ${offset.y}px) scale(${scale})`,
            cursor: scale > 1 ? 'grab' : 'default'
          }}
        />
        {safeImages.length > 1 ? (
          <button
            className="image-viewer-nav next"
            title="下一张"
            onClick={() => setCurrent((value) => (value + 1) % safeImages.length)}
          >
            <ChevronRight size={26} />
          </button>
        ) : null}
      </div>
    </div>
  );
}
