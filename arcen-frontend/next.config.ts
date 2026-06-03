import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  // maplibre-gl ships as ESM — transpile so Next.js can import it correctly
  transpilePackages: ["maplibre-gl"],
};

export default nextConfig;
