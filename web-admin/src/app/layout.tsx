import type { Metadata } from 'next';
import { Inter, Plus_Jakarta_Sans } from 'next/font/google';
import React from 'react';
import './globals.css';

const inter = Inter({
  subsets: ['latin', 'vietnamese'],
  variable: '--font-inter',
  display: 'swap',
});

const plusJakarta = Plus_Jakarta_Sans({
  subsets: ['latin', 'vietnamese'],
  variable: '--font-jakarta',
  weight: ['500', '600', '700'],
  display: 'swap',
});

export const metadata: Metadata = {
  title: 'SmartAttendance — Cổng Quản Trị Nhân Sự & Ca Làm Việc',
  description: 'Quản lý chi nhánh, xếp ca tuần, phê duyệt đơn từ và tính lương cho Công ty & Quán Cafe',
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="vi" className={`${inter.variable} ${plusJakarta.variable}`}>
      <body className="font-sans min-h-screen bg-[#FAFAFA] text-zinc-950">{children}</body>
    </html>
  );
}
