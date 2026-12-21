from functools import lru_cache

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    env: str = "dev"  # dev | test | prod
    database_url: str = "postgresql+asyncpg://qayda:qayda@db:5432/qayda"

    jwt_secret: str = "change-me"
    access_token_minutes: int = 60 * 24
    refresh_token_days: int = 60

    # OTP: in "log" mode codes are written to the server log (and returned in dev/test).
    sms_provider: str = "log"  # log | eskiz
    eskiz_email: str = ""
    eskiz_password: str = ""
    otp_ttl_seconds: int = 300
    otp_max_attempts: int = 5
    otp_resend_seconds: int = 60
    otp_daily_limit: int = 10  # codes per phone per 24 h

    osrm_foot_url: str = "http://osrm-foot:5000"
    osrm_car_url: str = "http://osrm-car:5000"

    admin_username: str = "admin"
    admin_password: str = "change-me"
    session_secret: str = "change-me-too"

    media_dir: str = "/data/media"
    media_url: str = "/media"
    public_base_url: str = ""  # e.g. https://1-2-3-4.sslip.io

    # Student QR: rotating code window. A token is accepted in its own window and the
    # next one (clock skew / slow network), and can be redeemed only once.
    qr_window_seconds: int = 60

    # Menu prices older than this are flagged ``price_stale`` ("narx eskirgan boʻlishi mumkin").
    price_stale_days: int = 14

    timezone: str = "Asia/Tashkent"
    default_city: str = "urganch"


@lru_cache
def get_settings() -> Settings:
    return Settings()
