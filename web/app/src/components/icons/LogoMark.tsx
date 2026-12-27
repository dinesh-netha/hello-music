import logo from '@/assets/logo.png';

/** The Hello Music logo, `size` pixels square. */
export function LogoMark({ size = 20, className }: { size?: number; className?: string }) {
  return <img src={logo} width={size} height={size} alt="" aria-hidden="true" draggable={false} className={className} />;
}
