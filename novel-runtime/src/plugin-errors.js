// Adapted from https://github.com/lnreader/lnreader
// Copyright (c) 2021 Rajarshee Chatterjee, MIT
export const PluginError = {
  Captcha: 'Captcha error, please open in webview',
  Cloudflare: 'Cloudflare is blocking requests. Try again later.',
  RateLimited: 'Too many requests (429). Please try again later.',
  NotFound: 'Content not found (404), it may have been removed from this source.',
  NovelNotFound: 'Novel not found (404), it may have been removed from this source.',
  ChapterNotFound: 'Chapter not found (404), it may have been removed from this source.',
  AuthRequired: 'Authentication required. Please log in via WebView.',
  EmptyContent: 'No readable content was found.',
  InvalidResponse: 'Invalid response from source.',
  NetworkError: 'Could not reach site, please try to open in webview.',
};

const CODES = Object.values(PluginError);

const CODE_OF_STATUS = {
  401: PluginError.AuthRequired,
  403: PluginError.Cloudflare,
  404: PluginError.NotFound,
  429: PluginError.RateLimited,
  503: PluginError.Cloudflare,
};

const CHALLENGE_TITLES = [
  'bot verification',
  'you are being redirected...',
  'un instant...',
  'one moment...',
  'just a moment...',
  'redirecting...',
  'attention required! | cloudflare',
];

function hostWithoutTld(url) {
  const match = url.match(/^https?:\/\/([^/?#]+)/i);
  const parts = (match ? match[1] : '').toLowerCase().replace(/^www\./, '').split('.');
  if (parts.length > 1) parts.pop();
  return parts.join('.');
}

export function createPluginError(code, { message, status, url } = {}) {
  const error = new Error(message || code);
  error.name = 'PluginError';
  error.code = code;
  if (status !== undefined) error.status = status;
  if (url) error.url = url;
  return error;
}

export function httpError(status, message, url) {
  const code = CODE_OF_STATUS[status] || PluginError.NetworkError;
  const fallback =
    code === PluginError.NetworkError && status
      ? `Could not reach site (${status}), please try to open in webview.`
      : code;
  return createPluginError(code, { status, message: message || fallback, url });
}

export function checkResponse(response, { search, notFoundCode, message } = {}) {
  const { ok, status, url } = response;
  if (ok || (search && status === 404)) return response;
  if (status === 404 && notFoundCode) throw createPluginError(notFoundCode, { status, message, url });
  throw httpError(status, message, url);
}

export function isChallengeHtml(html, requestUrl, responseUrl) {
  if (requestUrl && responseUrl) {
    const asked = hostWithoutTld(requestUrl);
    const answered = hostWithoutTld(responseUrl);
    if (asked && answered && asked !== answered) return true;
  }
  const match = html.match(/<title[^>]*>([^<]*)<\/title>/i);
  const title = match ? match[1].trim().toLowerCase() : '';
  return CHALLENGE_TITLES.includes(title) || /\bcloudflare\b/.test(title);
}

export function assertNoChallenge(html, requestUrl, responseUrl, message) {
  if (!isChallengeHtml(html, requestUrl, responseUrl)) return;
  throw createPluginError(PluginError.Captcha, { status: 403, message, url: responseUrl || requestUrl });
}

export function isPluginError(error) {
  return error instanceof Error && CODES.includes(error.code);
}
