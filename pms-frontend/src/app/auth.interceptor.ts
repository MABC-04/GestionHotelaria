import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';

import { AuthService } from './auth.service';

/**
 * Añade el JWT a las peticiones privadas de la API. Las rutas `/api/publico/**`
 * usan su propia credencial en `Authorization` y un 401 público no debe cerrar
 * la sesión administrativa.
 */
export const authInterceptor: HttpInterceptorFn = (peticion, siguiente) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  const esPublica = peticion.url.startsWith('/api/publico/');
  const token = auth.sesion()?.token;
  const autorizada = token && !esPublica
    ? peticion.clone({ setHeaders: { Authorization: `Bearer ${token}` } })
    : peticion;
  return siguiente(autorizada).pipe(
    catchError((error: unknown) => {
      if (!esPublica && peticion.url.startsWith('/api/') && error instanceof HttpErrorResponse && error.status === 401) {
        auth.logout();
        if (router.url !== '/login') void router.navigate(['/login']);
      }
      return throwError(() => error);
    }),
  );
};
