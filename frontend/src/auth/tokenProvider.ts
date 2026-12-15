type AccessTokenProvider = () => Promise<string | undefined>

let accessTokenProvider: AccessTokenProvider | undefined

export function registerAccessTokenProvider(
  provider: AccessTokenProvider | undefined,
) {
  accessTokenProvider = provider
}

export async function getAccessToken() {
  return accessTokenProvider?.()
}
