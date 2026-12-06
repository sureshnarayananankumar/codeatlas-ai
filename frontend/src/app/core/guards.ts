import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

export const authGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.isAuthenticated() ? true : inject(Router).createUrlTree(['/login']);
};

export const roleGuard =
  (min: string): CanActivateFn =>
  () => {
    const auth = inject(AuthService);
    return auth.hasRole(min) ? true : inject(Router).createUrlTree(['/dashboard']);
  };
