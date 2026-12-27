import React from "react";

interface IconProps {
  size?: number;
  className?: string;
}

/**
 * Wax seal keepsake emblem adapted from I miss Her Editor (ic_keepsake_seal.xml).
 */
export const KeepsakeSealIcon: React.FC<IconProps> = ({ size = 16, className }) => (
  <svg
    width={size}
    height={size}
    viewBox="0 0 24 24"
    fill="none"
    className={className}
    aria-hidden="true"
  >
    <path
      fill="currentColor"
      fillOpacity="0.22"
      d="M12,2.2C13.3,2.2 14.3,2.9 15.4,3.3C16.6,3.7 17.9,3.7 18.8,4.6C19.7,5.5 19.7,6.8 20.1,8C20.5,9.1 21.2,10.1 21.2,11.4C21.2,12.7 20.5,13.7 20.1,14.8C19.7,16 19.7,17.3 18.8,18.2C17.9,19.1 16.6,19.1 15.4,19.5C14.3,19.9 13.3,20.6 12,20.6C10.7,20.6 9.7,19.9 8.6,19.5C7.4,19.1 6.1,19.1 5.2,18.2C4.3,17.3 4.3,16 3.9,14.8C3.5,13.7 2.8,12.7 2.8,11.4C2.8,10.1 3.5,9.1 3.9,8C4.3,6.8 4.3,5.5 5.2,4.6C6.1,3.7 7.4,3.7 8.6,3.3C9.7,2.9 10.7,2.2 12,2.2Z"
    />
    <path
      stroke="currentColor"
      strokeWidth="1.25"
      fill="none"
      d="M12,4.6A6.8,6.8 0 1,0 12,18.2A6.8,6.8 0 1,0 12,4.6Z"
    />
    <path
      fill="currentColor"
      d="M12,15.8L11.25,15.12C8.6,12.72 6.85,11.13 6.85,9.2C6.85,7.62 8.08,6.4 9.65,6.4C10.55,6.4 11.41,6.82 12,7.48C12.59,6.82 13.45,6.4 14.35,6.4C15.92,6.4 17.15,7.62 17.15,9.2C17.15,11.13 15.4,12.72 12.75,15.13L12,15.8Z"
    />
    <path
      fill="currentColor"
      d="M12,21.2L12.6,22.4L13.8,23L12.6,23.6L12,24L11.4,23.6L10.2,23L11.4,22.4Z"
    />
  </svg>
);

/**
 * Pixel-art sunset castle, twilight lake & glowing horizon scenery adapted from
 * I miss Her Editor (res/drawable/skyline.xml).
 */
export const SunsetSkylineArt: React.FC<{ className?: string }> = ({ className }) => (
  <svg
    viewBox="0 0 120 60"
    preserveAspectRatio="xMaxYMax slice"
    className={className}
    aria-hidden="true"
  >
    {/* Twilight stars, warm firefly glints, and sunset clouds */}
    <path
      fill="#FFF8E2"
      d="M29,14h1v2h2v1h-2v2h-1v-2h-2v-1h2z M109,9h1v2h2v1h-2v2h-1v-2h-2v-1h2z M50,5h1v1h-1z M72,11h1v1h-1z M44,24h1v1h-1z M63,8h1v1h-1z M89,6h1v1h-1z M114,25h1v1h-1z M37,9h1v1h-1z M21,22h1v1h-1z"
    />
    <path
      fill="#FFE9D2"
      fillOpacity="0.47"
      d="M13,30h5v-2h5v-2h7v2h3v1h7v2H13z M40,15h4v-2h8v2h5v1H40z M98,23h4v-1h5v-2h8v-2h6v7H98z M71,19h5v-2h4v-1h3v4H71z"
    />
    <path
      fill="#F7B799"
      fillOpacity="0.32"
      d="M16,31h18v1H16z M42,16h13v1H42z M100,24h19v1H100z"
    />
    {/* Distant silhouette birds */}
    <path
      fill="#6B343A"
      d="M43,21h2v1h1v-1h2v1h-1v1h-2v-1h-2z M51,18h1v1h1v-1h1v1h-3z"
    />
    {/* Golden-hour setting sun & soft halo */}
    <path
      fill="#FFD29B"
      fillOpacity="0.22"
      d="M59,15h8v1h3v2h2v2h2v3h1v8h-1v3h-2v2h-2v2h-3v1h-8v-1h-3v-2h-2v-2h-2v-3h-1v-8h1v-3h2v-2h2v-2h3z"
    />
    <path
      fill="#FFE1AC"
      fillOpacity="0.33"
      d="M60,17h6v1h2v1h2v2h1v2h1v6h-1v2h-1v2h-2v1h-2v1h-6v-1h-2v-1h-2v-2h-1v-2h-1v-6h1v-2h1v-2h2v-1h2z"
    />
    <path
      fill="#FFF1C2"
      d="M60,18h6v1h2v1h2v2h1v2h1v6h-1v2h-1v2h-2v1h-2v1h-6v-1h-2v-1h-2v-2h-1v-2h-1v-6h1v-2h1v-2h2v-1h2z"
    />
    <path fill="#F2A47E" d="M49,28h11v1H49z M65,31h14v1H65z M44,33h15v1H44z" />
    {/* Warm terracotta & dusty-rose mountain ridges and twilight lake */}
    <path
      fill="#B86B64"
      d="M1,44h9v-2h6v-3h4v-2h4v-3h4v1h3v2h4v-3h4v-3h3v-2h3v2h3v2h2v2h4v2h4v2h5v-2h4v-2h3v-2h4v-3h6v2h5v3h7v-3h9v-2h6v-2h4v-2h6v-1h4v25H1z"
    />
    <path
      fill="#7E3E44"
      d="M7,48h8v-2h9v-2h5v-1h5v-2h4v-2h4v1h4v2h4v2h7v1h8v-2h5v-1h6v-3h4v-2h6v-2h7v4h13v-5h9v-3h6v19H7z"
    />
    <path fill="#CA7E6C" d="M7,48H119V60H7z" />
    <path
      fill="#FFE1A8"
      d="M59,48h9v1h-9z M57,50h7v1h-7z M68,50h3v1h-3z M60,52h8v1h-8z M57,54h4v1h-4z M64,55h5v1h-5z"
    />
    <path fill="#F7BE8B" d="M54,49h4v1h-4z M69,52h5v1h-5z M61,56h6v1h-6z" />
    {/* Keepsake sunset castle with warm lantern windows */}
    <path
      fill="#421F28"
      d="M81,42V28h-1v-2h2v-3h2v-4h1v4h2v3h2v2h-1v3h2V19h-1v-2h2v-3h2v-3h2V4h1v7h2v3h2v3h2v2h-1v9h3v-6h-1v-1h2v-2h1v-3h1v3h1v2h2v1h-1v21z"
    />
    <path
      fill="#76383D"
      d="M81,28h4v11h-4z M90,19h6v17h-6z M104,22h3v15h-3z M86,31h3v-2h2v2h2v-2h2v2h3v-2h2v2h4v7H86z"
    />
    <path fill="#F58F86" d="M96,4h4v1h4v3h-4V7h-4z" />
    <path
      fill="#FFE190"
      d="M83,30h1v3h-1z M92,21h1v3h-1z M95,21h1v3h-1z M98,21h1v3h-1z M105,25h1v2h-1z M98,33h2v3h-2z M90,33h1v2h-1z"
    />
    <path
      fill="#4F252E"
      d="M120,34h-6v2h-6v2h-7v-1h-9v-1h-6v2h-6v2h-3v3h-3v3h-3v2h6v2h5v2h17v4h21z M0,43h13v-3h10v2h10v2h7v3h7v2h6v2H0z"
    />
    {/* Foreground pine silhouettes */}
    <path
      fill="#271218"
      d="M16,60v-8h8v-1h6v-3h2v-3h2v-3h1v3h2v3h2v4h6v2h7v2h4v2h11v-1h8v-2h6v-2h3v-3h2v-3h1v3h2v2h4v-5h2v-3h2v-4h1v4h2v3h2v1h5v-4h-2v-2h2v-3h2v-3h1v-3h1v3h1v3h2v3h2v-3h1v-5h1v-3h1v3h1v26z"
    />
  </svg>
);

/**
 * Hairline editorial divider fading at both ends, with optional antique diamond ornament
 * adapted from OrnateDivider in I miss Her Editor.
 */
export const OrnateDivider: React.FC<{ ornate?: boolean; className?: string }> = ({
  ornate = false,
  className = "",
}) => (
  <div
    className={`ornate-divider ${ornate ? "ornate-divider-gem" : ""} ${className}`}
    role="separator"
    aria-hidden="true"
  >
    <span className="ornate-line ornate-line-left" />
    {ornate && (
      <span className="ornate-center">
        <span className="ornate-dot" />
        <span className="ornate-diamond" />
        <span className="ornate-dot" />
      </span>
    )}
    <span className="ornate-line ornate-line-right" />
  </div>
);

interface KeepsakeBannerProps {
  kicker: string;
  title: string;
  subtitle?: string;
  statusLabel: string;
  statusTone?: "ok" | "warn" | "danger";
  compact?: boolean;
}

/**
 * Sunset Keepsake Hero Banner modeled after LibraryBanner in I miss Her Editor.
 */
export const KeepsakeBanner: React.FC<KeepsakeBannerProps> = ({
  kicker,
  title,
  subtitle,
  statusLabel,
  statusTone = "ok",
  compact = false,
}) => (
  <section className={`keepsake-banner ${compact ? "keepsake-banner-compact" : ""}`}>
    <SunsetSkylineArt className="keepsake-banner-skyline" />
    <div className="keepsake-banner-scrim" aria-hidden="true" />
    <div className="keepsake-banner-body">
      <div className="editorial-kicker">
        <KeepsakeSealIcon size={14} className="kicker-seal" />
        <span>{kicker}</span>
      </div>
      <h1 className="keepsake-banner-title">{title}</h1>
      {subtitle && !compact && <p className="keepsake-banner-sub">{subtitle}</p>}
      <div className="keepsake-status-pill">
        <span className={`status-dot status-dot-${statusTone}`} />
        <span>{statusLabel}</span>
      </div>
    </div>
  </section>
);
