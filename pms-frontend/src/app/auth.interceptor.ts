import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';

import { AuthService } from './auth.service';

/** Añade el JWT a todas las peticiones de la API. */
export const authInterceptor: HttpInterceptorFn = (peticion, siguiente) => {
  const token = inject(AuthService).sesion()?.token;
  return siguiente(
    token ? peticion.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : peticion,
  );
};
