# 3. Weight goals use Hall's linear model

The usual rule of 7,700 kcal per kilogram ignores that a lighter body uses less energy. It overstates weight loss by about half after six months. Happen uses the linear model by Hall et al. (2011) in `domain/BodyModel.kt` for targets, dates and measured energy use.

Hall's full model was only used for comparison. The linear one stays within 0.3 kg of it over a year and is short enough to check by hand. Sources: `docs/research/smart-coaching.md`.

**Consequences**

- A goal date gives a realistic target, and an unrealistic one is refused.
- Happen only suggests a new target. Nothing changes until it is accepted.
