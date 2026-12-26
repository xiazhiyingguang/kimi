from functools import lru_cache
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    app_name: str = "WanderPop Travel Social API"
    app_version: str = "1.1.0"
    env: str = "development"

    database_url: str = "sqlite:///./wanderpop.db"
    db_pool_size: int = 5
    db_max_overflow: int = 10

    supabase_url: str = "https://yexhjqpmdkttjibqhdgh.supabase.co"
    supabase_publishable_key: str = ""
    supabase_secret_key: str = ""

    jwt_secret: str = "wanderpop-dev-secret-change-in-production-2026"
    jwt_algorithm: str = "HS256"
    jwt_expire_hours: int = 168

    llm_base_url: str = "https://api.deepseek.com/v1"
    llm_api_key: str = ""
    llm_model: str = "deepseek-chat"

    tencent_map_web_key: str = ""
    amap_web_key: str = ""
    upload_dir: str = "./uploads"


@lru_cache
def get_settings() -> Settings:
    return Settings()
