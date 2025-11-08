import os
import dspy
from dspy import Example
import uvicorn
from pydantic import BaseModel
from fastapi import FastAPI
from dotenv import load_dotenv
from typing import Literal

load_dotenv()
app = FastAPI()

lm = dspy.LM("openai/gpt-4o-mini", api_key=os.environ['OPENAI_API_KEY'])
dspy.configure(lm=lm)

class QuestionExample(BaseModel):
    question_example: str
    bat_dimension: str

class ScoreInput(BaseModel):
    asked_question: str
    bat_dimension: str
    user_answer: str

class NextQuestion(dspy.Signature):
    """Giving a question example and the Burnout Assessment Tool (BAT) dimension 
    formulate the next question, a professional therapist would ask."""

    question_example: str = dspy.InputField(desc="The question example.")
    bat_dimension: str = dspy.InputField()
    next_question: str = dspy.OutputField()

class Score(dspy.Signature):
    """Giving an asked question, the Burnout Assessment Tool (BAT) dimension the qustion was asked in
    and the user answer, score the answer."""

    asked_question: str = dspy.InputField()
    bat_dimension: str = dspy.InputField()
    user_answer: str = dspy.InputField()
    score: Literal["never", "rarely", "sometimes", "often", "always"] = dspy.OutputField()

@app.post("/next-question")
async def next_question(data: QuestionExample):
      next_question = dspy.Predict(NextQuestion)
      prediction = next_question(question_example=data.question_example, bat_dimension=data.bat_dimension)
      return prediction

@app.post("/score-answer")
async def score_answer(data: ScoreInput):
      score = dspy.Predict(Score)
      prediction = score(asked_question=data.asked_question, bat_dimension=data.bat_dimension, user_answer=data.user_answer)
      return prediction
    
if __name__ == "__main__":
    uvicorn.run(app, host="0.0.0.0", port=7860)