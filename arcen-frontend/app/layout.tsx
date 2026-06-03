import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "Arcen — Real-Time Traffic Routing Simulator",
  description:
    "High-performance graph-theory traffic simulation. 500+ autonomous vehicles navigating real OpenStreetMap road networks via Dijkstra, A*, and Bidirectional Dijkstra algorithms in real-time.",
  keywords: ["traffic simulation", "graph theory", "A*", "Dijkstra", "OpenStreetMap", "real-time"],
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en" suppressHydrationWarning>
      <head>
        <link rel="preconnect" href="https://fonts.googleapis.com" />
        <link rel="preconnect" href="https://fonts.gstatic.com" crossOrigin="anonymous" />
        <link
          href="https://fonts.googleapis.com/css2?family=Inter:wght@300;400;500;600;700&display=swap"
          rel="stylesheet"
        />
        {/* Apply saved theme before first paint to prevent flash */}
        <script
          dangerouslySetInnerHTML={{
            __html: `(function(){try{if(localStorage.getItem('arcen-theme')==='dark')document.documentElement.classList.add('dark');}catch(e){}})()`,
          }}
        />
      </head>
      <body suppressHydrationWarning>{children}</body>
    </html>
  );
}
