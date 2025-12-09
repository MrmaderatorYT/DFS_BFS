import pandas as pd
import matplotlib.pyplot as plt
import seaborn as sns
from pathlib import Path

INPUT_FILENAME = "results.tsv"
OUTPUT_DIR_NAME = "graphs"


def setup_environment(output_dir: Path):
    """Створює директорію для графіків та налаштовує стиль."""
    output_dir.mkdir(parents=True, exist_ok=True)
    sns.set_theme(style="whitegrid")


def load_data(filepath: Path) -> pd.DataFrame:
    """Завантажує та готує дані."""
    if not filepath.exists():
        raise FileNotFoundError(f"Файл '{filepath}' не знайдено.")

    df = pd.read_csv(filepath, sep="\t")

    if "average_time_sec" in df:
        df["time_ms"] = df["average_time_sec"] * 1000

    return df


def plot_graph(df_sub: pd.DataFrame, method: str, rep: str, output_dir: Path):
    """Створює та зберігає один графік."""
    plt.figure(figsize=(10, 6))
    sns.lineplot(
        data=df_sub,
        x="density",
        y="time_ms",
        hue="nodes",
        markers=True,
        dashes=False
    )

    plt.title(f"{method} [{rep}]")
    plt.xlabel("Щільність графа (%)")
    plt.ylabel("Час (мс)")
    plt.tight_layout()

    out_path = output_dir / f"{method}_{rep}.png"
    plt.savefig(out_path, dpi=300)
    plt.close()

    print(f"Збережено: {out_path}")


def main():
    base_path = Path(__file__).parent
    input_path = base_path / INPUT_FILENAME
    output_dir = base_path / OUTPUT_DIR_NAME

    try:
        setup_environment(output_dir)
        df = load_data(input_path)

        grouped = df.groupby(["method", "representation"])

        print(f"Генерація графіків у '{output_dir}'...")

        for (method, rep), sub_df in grouped:
            plot_graph(sub_df, method, rep, output_dir)

        print("Готово.")

    except Exception as e:
        print(f"Помилка: {e}")


if __name__ == "__main__":
    main()
