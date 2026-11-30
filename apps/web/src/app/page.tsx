'use client';

import React, { useState, useEffect } from 'react';

interface VersionInfo {
  versionName: string;
  versionCode: number;
  downloadUrl: string;
  releaseNotes: string;
  forceUpdate: boolean;
  minSupportedVersionCode: number;
  updatedAt: string;
}

export default function Home() {
  const [version, setVersion] = useState<VersionInfo | null>(null);
  const [loading, setLoading] = useState(true);
  const [downloading, setDownloading] = useState(false);
  const [downloadProgress, setDownloadProgress] = useState(0);

  useEffect(() => {
    fetchVersion();
  }, []);

  const fetchVersion = async () => {
    try {
      const res = await fetch('/api/version', { cache: 'no-store' });
      if (res.ok) {
        const data = await res.json();
        setVersion(data);
      }
    } catch (err) {
      console.error('Failed to fetch version:', err);
    } finally {
      setLoading(false);
    }
  };

  const handleDownload = async () => {
    if (!version) return;
    setDownloading(true);
    setDownloadProgress(0);

    try {
      const res = await fetch(version.downloadUrl);
      if (!res.ok) throw new Error('Download failed');

      const contentLength = res.headers.get('content-length');
      const total = contentLength ? parseInt(contentLength, 10) : 0;
      let loaded = 0;

      const reader = res.body?.getReader();
      const chunks: BlobPart[] = [];

      while (reader) {
        const doneValue = await reader.read();
        if (doneValue.done) break;
        chunks.push(doneValue.value);
        loaded += doneValue.value.length;
        if (total > 0) {
          setDownloadProgress(Math.round((loaded / total) * 100));
        }
      }

      const blob = new Blob(chunks, { type: 'application/vnd.android.package-archive' });
      const url = window.URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `universal-translator-v${version.versionName}.apk`;
      document.body.appendChild(a);
      a.click();
      window.URL.revokeObjectURL(url);
      document.body.removeChild(a);
    } catch (err) {
      console.error('Download error:', err);
      alert('Download failed. Please try again.');
    } finally {
      setDownloading(false);
      setDownloadProgress(0);
    }
  };

  if (loading) {
    return (
      React.createElement('div', { className: 'min-h-screen flex items-center justify-center bg-gray-50' },
        React.createElement('div', { className: 'animate-spin rounded-full h-12 w-12 border-b-2 border-blue-600' })
      )
    );
  }

  return React.createElement('main', { className: 'min-h-screen bg-gray-50 py-12' },
    React.createElement('div', { className: 'max-w-2xl mx-auto px-4' },
      React.createElement('div', { className: 'text-center mb-12' },
        React.createElement('h1', { className: 'text-4xl font-bold text-gray-900 mb-4' }, 'UniversalTranslator'),
        React.createElement('p', { className: 'text-xl text-gray-600' }, 'Live translation for any video, any language')
      ),

      version && React.createElement('div', { className: 'bg-white rounded-xl shadow-sm border border-gray-200 p-8' },
        React.createElement('div', { className: 'flex items-center justify-between mb-6' },
          React.createElement('h2', { className: 'text-2xl font-semibold text-gray-900' },
            `Android App v${version.versionName} (build ${version.versionCode})`),
          React.createElement('span', {
            className: version.forceUpdate
              ? 'px-3 py-1 rounded-full text-sm font-medium bg-red-100 text-red-800'
              : 'px-3 py-1 rounded-full text-sm font-medium bg-green-100 text-green-800'
          }, version.forceUpdate ? 'Mandatory Update' : 'Optional Update')
        ),

        React.createElement('div', { className: 'mb-6 p-4 bg-gray-50 rounded-lg' },
          React.createElement('h3', { className: 'font-medium text-gray-900 mb-2' }, 'Release Notes'),
          React.createElement('p', { className: 'text-gray-600 whitespace-pre-wrap' }, version.releaseNotes)
        ),

        React.createElement('div', { className: 'mb-6 text-sm text-gray-500' },
          `Last updated: ${new Date(version.updatedAt).toLocaleString()}`
        ),

        React.createElement('button', {
          onClick: handleDownload,
          disabled: downloading,
          className: 'w-full py-3 px-6 bg-blue-600 text-white font-semibold rounded-lg hover:bg-blue-700 disabled:opacity-50 disabled:cursor-not-allowed transition-colors'
        },
          downloading
            ? React.createElement(React.Fragment, null,
                'Downloading... ',
                downloadProgress,
                '%'
              )
            : `Download APK (${version.downloadUrl.endsWith('.apk') ? 'Direct APK' : 'Latest Build'})`
        ),

        downloading && downloadProgress > 0 && React.createElement('div', { className: 'mt-4' },
          React.createElement('div', { className: 'w-full bg-gray-200 rounded-full h-2' },
            React.createElement('div', {
              className: 'bg-blue-600 h-2 rounded-full transition-all duration-300',
              style: { width: `${downloadProgress}%` }
            })
          ),
          React.createElement('p', { className: 'text-sm text-gray-500 mt-1 text-center' }, `${downloadProgress}%`)
        ),

        React.createElement('div', { className: 'mt-8 p-4 bg-blue-50 rounded-lg border border-blue-100' },
          React.createElement('h3', { className: 'font-medium text-blue-900 mb-2' }, 'Installation Instructions'),
          React.createElement('ol', { className: 'text-sm text-blue-800 space-y-2 list-decimal list-inside' },
            React.createElement('li', null, 'Enable "Install unknown apps" for your browser in Android Settings'),
            React.createElement('li', null, 'Open the downloaded APK from your notifications or Files app'),
            React.createElement('li', null, 'Tap "Install" and grant permissions when prompted'),
            React.createElement('li', null, 'Open UniversalTranslator and configure your backend URL in Settings')
          )
        ),

        React.createElement('div', { className: 'mt-6 p-4 bg-yellow-50 rounded-lg border border-yellow-100' },
          React.createElement('h3', { className: 'font-medium text-yellow-900 mb-2' }, 'Required Permissions'),
          React.createElement('ul', { className: 'text-sm text-yellow-800 space-y-1 list-disc list-inside' },
            React.createElement('li', null, 'Microphone (for audio capture)'),
            React.createElement('li', null, 'Screen capture / MediaProjection (for system audio)'),
            React.createElement('li', null, 'Display over other apps (for floating subtitles)'),
            React.createElement('li', null, 'Battery optimization exemption (for background capture)')
          )
        )
      ),

      !version && React.createElement('div', { className: 'bg-white rounded-xl shadow-sm border border-gray-200 p-8 text-center' },
        React.createElement('p', { className: 'text-gray-600' }, 'Unable to load version info. Please check your configuration.')
      ),

      React.createElement('div', { className: 'mt-12 text-center text-sm text-gray-500' },
        React.createElement('p', null, 'Powered by UniversalTranslator Backend'),
        React.createElement('p', { className: 'mt-1' },
          'WebSocket: ',
          React.createElement('code', { className: 'bg-gray-100 px-1 rounded' }, '/v1/translation/sessions/{id}/stream')
        )
      )
    )
  );
}