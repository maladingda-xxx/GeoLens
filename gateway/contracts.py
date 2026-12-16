"""GeoLens wire types. Match Kotlin String.length, including surrogate pairs."""
import json
import re
from pathlib import Path
from typing import Annotated, Literal
from uuid import UUID

from pydantic import AfterValidator, BaseModel, ConfigDict, Field, model_validator


def decode(raw):
    def unique(pairs):
        value = dict(pairs)
        if len(value) != len(pairs):
            raise ValueError("duplicate key")
        return value
    return json.loads(raw, object_pairs_hook=unique)


def text(limit):
    def validate(value):
        if not value.strip() or len(value.encode("utf-16-le")) > limit * 2 or "\x00" in value:
            raise ValueError("invalid text")
        return value
    return Annotated[str, AfterValidator(validate)]


Short = text(80)
Note = text(500)
Category = Literal["ROCK", "PLANT", "FOSSIL", "LANDFORM", "UNKNOWN"]
Clues = Annotated[list[Note], Field(min_length=1, max_length=6)]
ASSETS = Path(__file__).resolve().parents[1] / "core/data/src/main/assets/field"
FACTS = decode((ASSETS / "facts.json").read_bytes())
TEMPLATES = {t["id"]: t for t in decode((ASSETS / "mission_templates.json").read_bytes())["templates"]
             if t["category"] is not None}  # Exclude the demo-only task.


class Strict(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)


class Input(Strict):
    requestId: Annotated[str, Field(max_length=36)]
    locale: Literal["zh-CN"]

    @model_validator(mode="after")
    def valid_id(self):
        if str(UUID(self.requestId)) != self.requestId:
            raise ValueError("expected UUID")
        return self


class Context(Strict):
    category: Category
    clues: Clues


class Turn(Strict):
    question: Note
    answer: text(2000)


class Ask(Input):
    context: Context
    history: list[Turn] = Field(max_length=8)
    question: Note


class Evolve(Input):
    context: Context
    factCatalogVersion: Short
    allowedFactIds: list[Short] = Field(max_length=128)

    def catalog(self):
        if self.factCatalogVersion != FACTS["version"]:
            return {}
        return {f["id"]: f["statement"] for f in FACTS["facts"] if f["id"] in self.allowedFactIds}


class Suggest(Input):
    interests: list[Category] = Field(default_factory=list, max_length=5)
    recentCategoryCounts: dict[Category, Annotated[int, Field(ge=0, le=2147483647)]] = Field(default_factory=dict)


class Candidate(Strict):
    label: Short
    reason: Note


class Analysis(Context):
    title: Short
    candidates: list[Candidate] = Field(max_length=3)
    uncertainty: Note
    nextObservation: Note
    timelineEligible: bool

    @model_validator(mode="after")
    def evidence(self):
        if self.category != "UNKNOWN" and not self.candidates:
            raise ValueError("missing candidate")
        if self.timelineEligible and self.category not in ("ROCK", "FOSSIL", "LANDFORM"):
            raise ValueError("not geological")
        return self


class Answer(Strict):
    answer: text(2000)
    uncertainty: Note


class Stage(Strict):
    name: Short
    sceneCue: Literal["DEPOSITION", "LIFT", "EROSION", "PRESENT", "STATIC"]
    reconstruction: Note | None
    factIds: list[Short] = Field(max_length=16)


AGE_CLAIM = re.compile(r"(?:[0-9一二三四五六七八九十百千万亿]+(?:[.．][0-9]+)?\s*(?:[万亿千百]*年|Ma\b|Ga\b|Myr\b))", re.I)


class Evolution(Strict):
    title: Short
    stages: list[Stage] = Field(min_length=3, max_length=8)

    def result(self, request):
        data = self.model_dump()
        if AGE_CLAIM.search(self.title):
            raise ValueError("unsupported date")
        catalog = request.catalog()
        for index, stage in enumerate(data["stages"]):
            if AGE_CLAIM.search(stage["name"]) or AGE_CLAIM.search(stage["reconstruction"] or ""):
                raise ValueError("unsupported date")
            if not stage["reconstruction"] and not stage["factIds"]:
                raise ValueError("empty stage")
            if not set(stage["factIds"]).issubset(catalog):
                raise ValueError("unknown fact")
            stage.update(order=index, age=None)
        return data


class Suggestion(Strict):
    templateId: Short
    reasonCode: Literal["INTEREST", "RECENT_ACTIVITY", "GENERAL"]


class Suggestions(Strict):
    suggestions: list[Suggestion] = Field(min_length=1, max_length=3)

    def result(self, request):
        seen = set()
        data = self.model_dump()
        for item in data["suggestions"]:
            key, reason = item["templateId"], item["reasonCode"]
            if key not in TEMPLATES or key in seen:
                raise ValueError("invalid template")
            seen.add(key)
            category = TEMPLATES[key]["category"]
            if reason == "INTEREST" and category not in request.interests:
                raise ValueError("unsupported interest")
            if reason == "RECENT_ACTIVITY" and not request.recentCategoryCounts.get(category):
                raise ValueError("unsupported activity")
            item["category"] = category
        return data


class Fault(Exception):
    def __init__(self, status, code):
        self.status, self.code = status, code


def validate_reply(request, raw):
    if isinstance(request, Ask):
        return Answer.model_validate(raw).model_dump()
    if isinstance(request, Evolve):
        if raw == {"insufficient": True} and raw["insufficient"] is True:
            raise Fault(422, "INSUFFICIENT_EVIDENCE")
        return Evolution.model_validate(raw).result(request)
    if isinstance(request, Suggest):
        return Suggestions.model_validate(raw).result(request)
    return Analysis.model_validate(raw).model_dump()
