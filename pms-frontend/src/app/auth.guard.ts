import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';

import { AuthService } from './auth.service';

/** Protege las rutas de reservas; la sonda y el tablero siguen siendo públicas. */
export const autenticadoGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  return auth.autenticado() ? true : router.createUrlTree(['/login']);
};

/** Complemento de navegación; la autorización definitiva permanece en el backend. */
export function permisoGuard(permiso: string): CanActivateFn {
  return () => {
    const auth = inject(AuthService);
    const router = inject(Router);
    if (!auth.autenticado()) return router.createUrlTree(['/login']);
    return auth.tienePermiso(permiso) ? true : router.createUrlTree(['/']);
  };
}
