import type { SyntheticEvent } from 'react';

const FALLBACK = '/images/products/default.svg';

/** Shows a bundled placeholder when a product has no image or its URL is broken. */
export function ProductImage({ src, alt, className }: { src: string | null; alt: string; className?: string }) {
  const useFallback = (event: SyntheticEvent<HTMLImageElement>) => {
    const image = event.currentTarget;
    if (!image.src.endsWith(FALLBACK)) image.src = FALLBACK;
  };
  return <img src={src || FALLBACK} alt={alt} className={className} loading="lazy" onError={useFallback} />;
}
