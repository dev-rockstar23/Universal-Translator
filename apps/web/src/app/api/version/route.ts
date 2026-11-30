import { NextResponse } from 'next/server';

// This would typically come from a database or CI/CD system
// For now, we'll use a static version that can be updated
export const dynamic = 'force-dynamic';

export async function GET() {
  const versionInfo = {
    versionName: process.env.APP_VERSION_NAME || '1.0.0',
    versionCode: parseInt(process.env.APP_VERSION_CODE || '1', 10),
    downloadUrl: process.env.APP_DOWNLOAD_URL || '/app-debug.apk',
    releaseNotes: process.env.APP_RELEASE_NOTES || 'Initial release',
    forceUpdate: process.env.APP_FORCE_UPDATE === 'true',
    minSupportedVersionCode: parseInt(process.env.APP_MIN_VERSION_CODE || '1', 10),
    updatedAt: new Date().toISOString(),
  };

  return NextResponse.json(versionInfo, {
    headers: {
      'Cache-Control': 'no-cache, no-store, must-revalidate',
    },
  });
}