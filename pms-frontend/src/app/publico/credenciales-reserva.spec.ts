import {
  guardarClaveCheckout,
  guardarCredencialesReserva,
  leerClaveCheckout,
  leerCredencialesReserva,
  limpiarCredencialesReserva,
  olvidarCredencialPago,
} from './credenciales-reserva';

describe('credenciales públicas de reserva', () => {
  afterEach(() => sessionStorage.clear());

  it('conserva solo las credenciales de pago y consulta en la sesión del navegador', () => {
    guardarCredencialesReserva({ pago: 'pago-1', consulta: 'consulta-1' });
    guardarClaveCheckout('clave-pago');

    expect(leerCredencialesReserva()).toEqual({ pago: 'pago-1', consulta: 'consulta-1' });
    expect(leerClaveCheckout()).toBe('clave-pago');

    limpiarCredencialesReserva();
    expect(leerCredencialesReserva()).toBeNull();
    expect(leerClaveCheckout()).toBe('');
  });

  it('olvida la credencial de pago en un estado terminal y conserva la consulta', () => {
    guardarCredencialesReserva({ pago: 'pago-1', consulta: 'consulta-1' });
    guardarClaveCheckout('clave-pago');

    olvidarCredencialPago();

    expect(leerCredencialesReserva()).toEqual({ pago: '', consulta: 'consulta-1' });
    expect(leerClaveCheckout()).toBe('');
  });

  it('descarta contenido inválido o manipulado', () => {
    sessionStorage.setItem('pms.publico.credenciales', '{no-json');
    expect(leerCredencialesReserva()).toBeNull();

    sessionStorage.setItem('pms.publico.credenciales', JSON.stringify({ pago: 1 }));
    expect(leerCredencialesReserva()).toBeNull();
  });
});
