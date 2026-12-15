import React from "react";
import { image_path } from "../../environment";

interface ImageProps {
  className?: string;
  src: string;
  alt?: string;
  height?: number;
  width?: number;
  id?: string;
}

const ImageWithBasePath = ({ className, src, alt, height, width, id }: ImageProps) => {
  const isAbsolutePath =
    src.startsWith("/") || src.startsWith("http://") || src.startsWith("https://") || src.startsWith("data:");

  const fullSrc = isAbsolutePath ? src : `${image_path}${src.replace(/\\/g, "/")}`;


  return <img draggable={false} loading="lazy" className={className} src={fullSrc} height={height} alt={alt} width={width} id={id} />;
};

export default React.memo(ImageWithBasePath);
