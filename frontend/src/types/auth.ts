export interface AuthUserProfile {
  userId: string
  userCode: string
  username: string
  displayName: string
  phone?: string
  email?: string
  deptId?: string
  deptName?: string
  pmisId?: string
  accountAd?: string
}

export interface AuthMeResponse {
  loggedIn: boolean
  guest: boolean
  profile: AuthUserProfile
}
