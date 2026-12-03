package pe.edu.utp.icastay.ai;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AiHistoryPrivacyTest {
    @ParameterizedTest
    @ValueSource(strings = {
            "¿Cómo puedo reservar alojamiento en Ica?", "Consulta tus reservas desde IcaStay.",
            "No puedo confirmar reservas ni disponibilidad.", "No compartas tu contraseña.",
            "Nunca compartas contraseñas ni tokens.",
            "Usa contraseñas seguras y nunca compartas tokens.", "Recibirás un correo de confirmación.",
            "¿Qué es un token?", "Los tokens de sesión caducan.", "El correo es un medio de contacto.",
            "Puedes pagar con tarjeta desde la plataforma.", "Disponibilidad del 2030-01-02 al 2030-01-04",
            "Habitación 101, capacidad 2, precio por noche 150.00 PEN."})
    void allowsGenericHotelAndSecurityGuidanceInBothDirections(String text) {
        assertTrue(AiHistoryPrivacy.mayStore(text, "Consulta el catálogo"));
        assertTrue(AiHistoryPrivacy.mayStore("Orientación hotelera", text));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Mi contraseña es ejemplo", "password abc", "token: corto", "api_key=demo", "tokens: corto", "clave abc",
            "password is de", "token es para",
            "Bearer abc", "authorization: demo", "gsk_synthetic123", "sk-synthetic123",
            "eyJdemo.eyJdemo.signature", "usuario@example.test", "usuario @ example.test",
            "+51 999 123 456", "DNI 12345678", "pasaporte AB1234", "cvv 123", "PIN: 1234",
            "4111 1111 1111 1111", "IBAN ES9121000418450200051332", "mi cuenta bancaria",
            "Mi nombre es Persona Sintética", "Me llamo Persona Sintética", "Mi dirección es Calle Ejemplo 10",
            "Fecha de nacimiento 2000-01-01", "Mi reserva es ABC", "reserva: ABC", "reserva AB123",
            "Reserva a nombre de Persona Sintética", "Mi contraseña 2030-01-02", "2030-99-99",
            "password：demo", "to\u200bken: demo", "correo user@example.com"})
    void rejectsValuesAndAmbiguousPersonalDisclosuresInEitherDirection(String text) {
        assertFalse(AiHistoryPrivacy.mayStore(text, "Consulta el catálogo"));
        assertFalse(AiHistoryPrivacy.mayStore("Orientación hotelera", text));
    }
}
