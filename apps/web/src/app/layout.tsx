import type { Metadata } from 'next';
import './globals.css';

export const metadata: Metadata = {
  title: 'UniversalTranslator - Download Android App',
  description: 'Live translation for any video, any language',
};

export default function RootLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return (
    <html lang="en">
      <body className="antialiased">{children}</body>
    </html>
  );
}