export function hasRole(roles: readonly string[], requiredRole: string) {
  const expectedRole = requiredRole.toUpperCase()
  return roles.some((role) => role.toUpperCase() === expectedRole)
}
