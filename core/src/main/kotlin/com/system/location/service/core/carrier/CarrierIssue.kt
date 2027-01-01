package com.system.location.service.core.carrier

enum class CarrierIssue { MCC, MNC, NUMBER, OPERATOR, CITY, NO_RULE, GENERATE, EMPTY, SIZE, CARRIER_MCC_ZERO }

class CarrierInputException(val issue: CarrierIssue) : IllegalArgumentException(issue.name)
class CarrierGenerationException(val issue: CarrierIssue) : IllegalStateException(issue.name)
