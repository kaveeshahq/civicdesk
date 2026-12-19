package com.civicdesk.correspondence;

/** The kinds of thing that can happen to a letter's entry in the register. */
enum LetterActivityType {

	RECORDED,

	DETAILS_CHANGED,

	SENT,

	WITHDRAWN,

	CASE_LINKED,

	CASE_UNLINKED,

	FILE_ADDED,

	FILE_WITHDRAWN

}
